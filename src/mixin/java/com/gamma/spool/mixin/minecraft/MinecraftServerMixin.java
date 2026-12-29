package com.gamma.spool.mixin.minecraft;

import java.util.Arrays;
import java.util.Hashtable;
import java.util.List;
import java.util.function.IntConsumer;

import net.minecraft.command.ICommandSender;
import net.minecraft.network.NetworkSystem;
import net.minecraft.profiler.IPlayerUsage;
import net.minecraft.profiler.Profiler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.gui.IUpdatePlayerListBox;
import net.minecraft.server.management.ServerConfigurationManager;
import net.minecraftforge.common.DimensionManager;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.spool.config.ThreadManagerConfig;
import com.gamma.spool.config.ThreadsConfig;
import com.gamma.spool.core.SpoolLogger;
import com.gamma.spool.core.SpoolManagerOrchestrator;
import com.gamma.spool.thread.IThreadManager;
import com.gamma.spool.thread.KeyedPoolThreadManager;
import com.gamma.spool.thread.LBKeyedPoolThreadManager;
import com.gamma.spool.thread.ManagerNames;
import com.gamma.spool.util.MinecraftTasks;
import com.gamma.spool.util.concurrent.AsyncProfiler;
import com.gamma.spool.util.distancemk2.DistanceUtil;
import com.gamma.spool.util.distancemk2.WorldLinks;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntSet;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin implements ICommandSender, Runnable, IPlayerUsage {

    @Shadow
    private int tickCounter;
    @Shadow
    @Final
    @Mutable
    public Profiler theProfiler;
    @Shadow
    private ServerConfigurationManager serverConfigManager;
    @Shadow(remap = false)
    public Hashtable<Integer, long[]> worldTickTimes;
    @Final
    @Shadow
    private List<IUpdatePlayerListBox> tickables;

    @Invoker("func_147137_ag")
    public abstract NetworkSystem invoke_func_147137_ag();

    /** Ticks a dimension, this is a field so it isn't created every tick. */
    @Unique
    private final IntConsumer spool$dimensionTask = id -> MinecraftTasks
        .dimensionTask((MinecraftServer) (Object) this, id);

    /** Whether the dimensions can still be ticking after the server thread is done with its tick. */
    @Unique
    private boolean spool$ticksDuringSleep;

    /** Whether the dimensions have to tick after the server thread is done with this tick. */
    @Unique
    private boolean spool$tickAfterwards;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void init(CallbackInfo ci) {
        theProfiler = new AsyncProfiler(); // New async profiler.
    }

    @Unique
    private void spool$finishTick() {
        this.theProfiler.startSection("spoolFinishTick");
        this.theProfiler.startSection("spoolWaiting");
        SpoolManagerOrchestrator.REGISTERED_THREAD_MANAGERS.values()
            .forEach(IThreadManager::waitUntilAllTasksDone);
        WorldLinks.setTicking(false);
        this.theProfiler.endSection();
        this.theProfiler.endSection();
    }

    @Unique
    private void spool$tickDimensions() {
        Integer[] ids = DimensionManager.getIDs(this.tickCounter % 200 == 0);
        WorldLinks.update();
        WorldLinks.setTicking(ThreadsConfig.isDimensionThreadingEnabled() || DistanceUtil.enabled());

        if (!ThreadsConfig.isDimensionThreadingEnabled()) {
            for (int id : ids) spool$dimensionTask.accept(id);
            return;
        }

        KeyedPoolThreadManager dimensionManager = (KeyedPoolThreadManager) SpoolManagerOrchestrator.REGISTERED_THREAD_MANAGERS
            .get(ManagerNames.DIMENSION);

        if (dimensionManager instanceof LBKeyedPoolThreadManager) {
            ((LBKeyedPoolThreadManager) dimensionManager)
                .executeAll(ids, spool$dimensionTask, WorldLinks.hasGroups() ? WorldLinks::groupOf : null);
            return;
        }

        // One thread for each dimension.
        IntSet set = dimensionManager.getAllKeys();
        // Maybe not the best way... works though~~~
        // There aren't too many dimension IDs at any point in time, so it shouldn't introduce too much
        // overhead.
        for (int id : ids) {
            if (!set.contains(id)) dimensionManager.addKeyedThread(id, "Dimension " + id + "-Thread");
        }

        List<Integer> idList = Arrays.asList(ids);
        for (int id : set) {
            if (id != KeyedPoolThreadManager.DEFAULT_THREAD_KEY && !idList.contains(id))
                dimensionManager.removeKeyedThread(id);
        }

        if (!WorldLinks.hasGroups()) {
            for (final int id : ids) dimensionManager.execute(id, spool$dimensionTask::accept, id);
            return;
        }

        // Linked dimensions take turns, on the thread of the first one.
        Int2ObjectMap<IntList> groups = new Int2ObjectLinkedOpenHashMap<>();
        for (int id : ids) {
            int group = WorldLinks.groupOf(id);
            IntList members = groups.get(group);
            if (members == null) groups.put(group, members = new IntArrayList());
            members.add(id);
        }
        for (IntList members : groups.values()) dimensionManager
            .execute(members.getInt(0), () -> { for (int id : members) spool$dimensionTask.accept(id); });
    }

    @Unique
    private void spool$tickNetwork() {
        this.theProfiler.endStartSection("dim_unloading");
        DimensionManager.unloadWorlds(worldTickTimes);
        this.theProfiler.endStartSection("connection");
        this.invoke_func_147137_ag()
            .networkTick();
        this.theProfiler.endStartSection("players");
        this.serverConfigManager.sendPlayerInfoToAllPlayers();
        this.theProfiler.endStartSection("tickables");

        for (int i = 0; i < this.tickables.size(); ++i) {
            this.tickables.get(i)
                .update();
        }
    }

    /**
     * Unloading dimensions, handling packets of players and running commands all change the worlds, so none of that can
     * be done while the dimensions are ticking.
     *
     * @author BallOfEnergy01
     * @reason Reimplemented to allow for concurrency and threading.
     */
    @Overwrite
    public void updateTimeLightAndEntities() {
        if (ThreadManagerConfig.allowProcessingDuringSleep) {
            this.theProfiler.startSection("levels");
            net.minecraftforge.common.chunkio.ChunkIOExecutor.tick();
            spool$tickNetwork();
            spool$tickAfterwards = true;
        } else {
            this.theProfiler.startSection("levels");
            net.minecraftforge.common.chunkio.ChunkIOExecutor.tick();
            spool$tickDimensions();
            spool$finishTick();
            spool$tickNetwork();
        }

        this.theProfiler.endSection();
    }

    /**
     * Everything which is left from the last tick. Mods expect that nothing is ticking while they handle the server
     * tick events, so this has to be the first thing. The option can be changed at any time, so this is only about what
     * the last tick did.
     */
    @Inject(method = "tick", at = @At("HEAD"))
    private void tickHead(CallbackInfo ci) {
        spool$finishTickDuringSleep();
    }

    /** When singleplayer is paused, the worlds are saved without another tick. */
    @Inject(method = "saveAllWorlds", at = @At("HEAD"))
    private void saveAllWorldsHead(boolean dontLog, CallbackInfo ci) {
        spool$finishTickDuringSleep();
    }

    @Unique
    private void spool$finishTickDuringSleep() {
        if (!spool$ticksDuringSleep) return;
        spool$ticksDuringSleep = false;
        spool$finishTick();
    }

    /**
     * Last, so commands, saving, and the events of mods are done before the dimensions tick while the server sleeps.
     */
    @Inject(method = "tick", at = @At("RETURN"))
    private void tickReturn(CallbackInfo ci) {
        if (!spool$tickAfterwards) return;
        spool$tickAfterwards = false;
        spool$ticksDuringSleep = true;
        spool$tickDimensions();
        spool$startWorkers();
    }

    @Unique
    private void spool$startWorkers() {
        IThreadManager manager = SpoolManagerOrchestrator.REGISTERED_THREAD_MANAGERS.get(ManagerNames.DIMENSION);
        if (manager instanceof LBKeyedPoolThreadManager) ((LBKeyedPoolThreadManager) manager).startWorkers();
    }

    @Inject(method = "stopServer", at = @At("HEAD"))
    private void stopServerHead(CallbackInfo ci) {
        // The worlds are saved now, so nothing can be left from the last tick.
        if (!spool$ticksDuringSleep) return;
        spool$ticksDuringSleep = false;
        try {
            spool$finishTick();
        } catch (Throwable throwable) {
            SpoolLogger.error("Dimensions failed to tick while stopping the server.", throwable);
        }
    }

    @Inject(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/profiler/Profiler;startSection(Ljava/lang/String;)V",
            shift = At.Shift.AFTER,
            ordinal = 2))
    private void injectedTick(CallbackInfo ci) {
        if (!spool$ticksDuringSleep) {
            spool$finishTick(); // Finish this tick before tick times are tallied.
        }
    }
}

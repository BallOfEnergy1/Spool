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
        this.theProfiler.endSection();
        this.theProfiler.endSection();
    }

    @Unique
    private void spool$tickDimensions() {
        Integer[] ids = DimensionManager.getIDs(this.tickCounter % 200 == 0);

        if (!ThreadsConfig.isDimensionThreadingEnabled()) {
            for (int id : ids) spool$dimensionTask.accept(id);
            return;
        }

        KeyedPoolThreadManager dimensionManager = (KeyedPoolThreadManager) SpoolManagerOrchestrator.REGISTERED_THREAD_MANAGERS
            .get(ManagerNames.DIMENSION);

        if (dimensionManager instanceof LBKeyedPoolThreadManager) {
            ((LBKeyedPoolThreadManager) dimensionManager).executeAll(ids, spool$dimensionTask);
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

        for (final int id : ids) {
            dimensionManager.execute(id, spool$dimensionTask::accept, id);
        }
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
        // The option can be changed at any time, so this is only about what the last tick did.
        if (spool$ticksDuringSleep) {
            spool$ticksDuringSleep = false;
            spool$finishTick(); // Everything which is left from the last tick.
        }

        if (ThreadManagerConfig.allowProcessingDuringSleep) {
            this.theProfiler.startSection("levels");
            net.minecraftforge.common.chunkio.ChunkIOExecutor.tick();
            spool$tickNetwork();

            // Last, so the dimensions can continue to tick while the server thread is done with its tick and sleeps.
            this.theProfiler.endStartSection("dimensions");
            spool$ticksDuringSleep = true;
            spool$tickDimensions();
            if (this.tickCounter % 900 == 0) spool$finishTick(); // The worlds are saved now.
            else spool$startWorkers();
        } else {
            this.theProfiler.startSection("levels");
            net.minecraftforge.common.chunkio.ChunkIOExecutor.tick();
            spool$tickDimensions();
            spool$finishTick();
            spool$tickNetwork();
        }

        this.theProfiler.endSection();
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

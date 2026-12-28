package com.gamma.spool.mixin.minecraft;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.crash.CrashReport;
import net.minecraft.crash.CrashReportCategory;
import net.minecraft.profiler.Profiler;
import net.minecraft.util.IntHashMap;
import net.minecraft.util.ReportedException;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.NextTickListEntry;
import net.minecraft.world.World;
import net.minecraft.world.WorldProvider;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.storage.ISaveHandler;

import org.spongepowered.asm.lib.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.gammalib.util.concurrent.ConcurrentIntHashMap;
import com.gamma.spool.api.annotations.Synchronize;
import com.gamma.spool.async.ImmediateUpdatesAsync;
import com.gamma.spool.core.SpoolCompat;
import com.gamma.spool.core.SpoolLogger;
import com.gamma.spool.util.LightLock;
import com.gamma.spool.util.MinecraftTasks;
import com.gamma.spool.util.PendingTickList;
import com.gamma.spool.util.UnmodifiableTreeSet;
import com.gamma.spool.util.distancemk2.DistanceUtil;
import com.gamma.spool.util.distancemk2.IDistanceWorld;
import com.gamma.spool.util.distancemk2.TickBatch;
import com.gamma.spool.util.distancemk2.TickingBlocks;
import com.gamma.spool.util.randomtick.ChunkTick;
import com.gamma.spool.util.randomtick.RandomTicksAhead;
import com.google.common.base.Throwables;
import com.mitchej123.hodgepodge.config.FixesConfig;
import com.mitchej123.hodgepodge.hax.LongChunkCoordIntPairSet;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectLists;

// Apply before ArchaicFix mixins.
@Mixin(value = WorldServer.class, priority = 999)
public abstract class WorldServerMixin extends World {

    @Shadow
    @Mutable
    private Set<NextTickListEntry> pendingTickListEntriesHashSet;

    @Shadow
    @Mutable
    private List<NextTickListEntry> pendingTickListEntriesThisTick;

    @Shadow
    private TreeSet<NextTickListEntry> pendingTickListEntriesTreeSet;

    @Shadow
    @Mutable
    private IntHashMap entityIdMap;

    @Shadow
    public abstract void scheduleBlockUpdate(int p_147464_1_, int p_147464_2_, int p_147464_3_, Block p_147464_4_,
        int p_147464_5_);

    @Shadow
    private int blockEventCacheIndex;

    @Unique
    private final ReentrantLock spool$blockEventLock = new ReentrantLock();

    @Unique
    private PendingTickList spool$pendingTickList;

    @Unique
    private final RandomTicksAhead spool$randomTicks = new RandomTicksAhead(this);

    @Unique
    private ThreadLocal<Integer> spool$currentBlockUpdateRecursiveCallsPerThread = ThreadLocal.withInitial(() -> 0);

    public WorldServerMixin(ISaveHandler p_i45368_1_, String p_i45368_2_, WorldProvider p_i45368_3_,
        WorldSettings p_i45368_4_, Profiler p_i45368_5_) {
        super(p_i45368_1_, p_i45368_2_, p_i45368_3_, p_i45368_4_, p_i45368_5_);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void onInit(CallbackInfo ci) {

        // Pulling this out of play.
        pendingTickListEntriesTreeSet = new UnmodifiableTreeSet<>();

        // Now introducing, this better thing!
        spool$pendingTickList = new PendingTickList();
        pendingTickListEntriesHashSet = spool$pendingTickList;

        pendingTickListEntriesThisTick = ObjectLists.synchronize(new ObjectArrayList<>());
        entityIdMap = new ConcurrentIntHashMap();
    }

    @Inject(method = "initialize", at = @At("RETURN"))
    private void initialize(CallbackInfo ci) {
        if (pendingTickListEntriesHashSet == null) {
            if (spool$pendingTickList == null) spool$pendingTickList = new PendingTickList();
            pendingTickListEntriesHashSet = spool$pendingTickList;
        }
        if (pendingTickListEntriesTreeSet == null) pendingTickListEntriesTreeSet = new UnmodifiableTreeSet<>();
        if (entityIdMap == null) entityIdMap = new ConcurrentIntHashMap();
    }

    @Redirect(
        method = "tick()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/WorldServer;func_147456_g()V"))
    public void func_147456_g(WorldServer instance) {
        super.func_147456_g();

        TickBatch batch = DistanceUtil.begin(this);
        RandomTicksAhead chunks = spool$randomTicks;
        chunks.clear();
        updateLCG = ChunkTick.next(updateLCG);

        Iterator<ChunkCoordIntPair> iterator;
        if (SpoolCompat.isModLoadedFast(SpoolCompat.CompatibleMods.HODGEPODGE)
            && FixesConfig.fixTooManyAllocationsChunkPositionIntPair)
            iterator = ((LongChunkCoordIntPairSet) activeChunkSet).unsafeIterator();
        else iterator = activeChunkSet.iterator();
        while (iterator.hasNext()) {
            // Only used right here, because the unsafe iterator reuses one instance for every chunk.
            ChunkCoordIntPair pair = iterator.next();
            ChunkTick tick = chunks.add(pair.chunkXPos, pair.chunkZPos, updateLCG);
            if (batch != null) batch.add(tick.getX(), tick.getZ(), tick);
        }

        if (batch == null) {
            ChunkTick[] ticks = chunks.getAll();
            chunks.prepare(ticks, chunks.size());
            try {
                for (int i = 0; i < chunks.size(); i++) MinecraftTasks.chunkTask(this, ticks[i]);
            } finally {
                chunks.finish();
            }
            return;
        }

        LightLock light = ((IDistanceWorld) this).spool$getLightLock();
        batch.<ChunkTick>run(TickBatch.Phase.CHUNKS, chunks, tick -> {
            // Checking the light of new chunks takes thousands of light updates.
            light.beginShared();
            try {
                MinecraftTasks.chunkTask(this, tick);
            } finally {
                light.endShared();
            }
        }, (tick, error) -> Throwables.propagate(error));
    }

    /**
     * @author BallOfEnergy01
     * @reason Concurrency.
     */
    @Overwrite
    public boolean tickUpdates(boolean p_72955_1_) {

        int i = spool$pendingTickList.size();

        if (i > 1000) {
            i = 1000;
        }

        this.theProfiler.startSection("cleaning");
        NextTickListEntry entry;

        for (int j = 0; j < i; ++j) {
            entry = spool$pendingTickList.first();

            if (!p_72955_1_ && entry.scheduledTime > this.worldInfo.getWorldTotalTime()) {
                break;
            }

            spool$pendingTickList.remove(entry);
            this.pendingTickListEntriesThisTick.add(entry);
        }

        this.theProfiler.endSection();

        this.theProfiler.startSection("ticking");

        TickBatch batch = DistanceUtil.begin(this);
        if (batch != null) {
            if (!pendingTickListEntriesThisTick.isEmpty()) spool$tickBlocks(batch);
        } else {
            Iterator<NextTickListEntry> iterator = this.pendingTickListEntriesThisTick.iterator();

            // noinspection SynchronizeOnNonFinalField
            synchronized (pendingTickListEntriesThisTick) {
                while (iterator.hasNext()) {
                    entry = iterator.next();
                    iterator.remove();
                    spool$tickBlock(entry);
                }
            }
        }

        this.theProfiler.endSection();
        this.pendingTickListEntriesThisTick.clear();
        return !spool$pendingTickList.isEmpty();
    }

    @Unique
    private void spool$tickBlocks(TickBatch batch) {
        List<NextTickListEntry> list = pendingTickListEntriesThisTick;
        // Blocks can check whether they are still going to be updated in this tick, so this has to be the field.
        TickingBlocks ticking = new TickingBlocks(list);
        pendingTickListEntriesThisTick = ticking;
        try {
            for (NextTickListEntry entry : ticking) batch.add(entry.xCoord >> 4, entry.zCoord >> 4, entry);
            batch.<NextTickListEntry>run(TickBatch.Phase.BLOCK_UPDATES, entry -> {
                ticking.remove(entry);
                spool$tickBlock(entry);
            }, (entry, error) -> Throwables.propagate(error));
        } finally {
            pendingTickListEntriesThisTick = list;
        }
    }

    @Unique
    private void spool$tickBlock(NextTickListEntry entry) {
        int x = entry.xCoord;
        int y = entry.yCoord;
        int z = entry.zCoord;

        if (!this.checkChunksExist(x, y, z, x, y, z)) {
            this.scheduleBlockUpdate(x, y, z, entry.func_151351_a(), 0);
            return;
        }

        Block block = this.getBlock(x, y, z);
        if (block.getMaterial() == Material.air || !Block.isEqualTo(block, entry.func_151351_a())) return;

        try {
            block.updateTick(this, x, y, z, this.rand);
        } catch (Throwable throwable1) {
            CrashReport crashreport = CrashReport.makeCrashReport(throwable1, "Exception while ticking a block");
            CrashReportCategory crashreportcategory = crashreport.makeCategory("Block being ticked");
            int k;

            try {
                k = this.getBlockMetadata(x, y, z);
            } catch (Throwable throwable) {
                k = -1;
            }

            CrashReportCategory.func_147153_a(crashreportcategory, x, y, z, block, k);
            throw new ReportedException(crashreport);
        }
    }

    @Unique
    private Lock spool$lockBlockEvents(int x, int y, int z, Block block, int eventId, int eventParameter) {
        if (spool$blockEventLock == null) return null; // Still in the constructor of the world.
        spool$blockEventLock.lock();
        return spool$blockEventLock;
    }

    /** All distance threads share one list for these. */
    @Shadow
    @Synchronize(lock = "spool$lockBlockEvents")
    public abstract void addBlockEvent(int x, int y, int z, Block blockIn, int eventId, int eventParameter);

    /**
     * The world has two lists of block events, and switches to the other one before it goes through one. With the lock,
     * nobody can still be adding to that list afterwards.
     */
    @Redirect(
        method = "func_147488_Z",
        at = @At(
            value = "FIELD",
            opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/world/WorldServer;blockEventCacheIndex:I"))
    private void switchBlockEventList(WorldServer instance, int index) {
        spool$blockEventLock.lock();
        try {
            blockEventCacheIndex = index;
        } finally {
            spool$blockEventLock.unlock();
        }
    }

    /**
     * @author mitchej123
     * @reason Spatial index lookup
     */
    @Overwrite
    public List<NextTickListEntry> getPendingBlockUpdates(Chunk chunk, boolean remove) {
        final int minX = (chunk.xPosition << 4) - 2;
        final int maxX = minX + 18;
        final int minZ = (chunk.zPosition << 4) - 2;
        final int maxZ = minZ + 18;

        ObjectArrayList<NextTickListEntry> result = spool$pendingTickList.getInArea(minX, minZ, maxX, maxZ, remove);

        // Vanilla's second loop: scan pendingTickListEntriesThisTick
        for (NextTickListEntry entry : pendingTickListEntriesThisTick) {
            if (entry.xCoord >= minX && entry.xCoord < maxX && entry.zCoord >= minZ && entry.zCoord < maxZ) {
                if (result == null) result = new ObjectArrayList<>();
                result.add(entry);
            }
        }

        if (result != null) // noinspection unchecked
            Collections.sort(result);
        return result;
    }

    /**
     * @author BallOfEnergy01
     * @reason Concurrency.
     */
    @Overwrite
    public void scheduleBlockUpdateWithPriority(int x, int y, int z, Block block, int p_147454_5_, int p_147454_6_) {

        // Early initialization shenanigans, this will (at maximum) be run once per world.
        if (spool$pendingTickList == null) {
            spool$pendingTickList = new PendingTickList();
            pendingTickListEntriesHashSet = spool$pendingTickList;
        }

        boolean recursiveUpdateFix = SpoolCompat.isModLoadedFast(SpoolCompat.CompatibleMods.HODGEPODGE)
            && FixesConfig.limitRecursiveBlockUpdateDepth > 0;

        if (recursiveUpdateFix) {
            if (spool$currentBlockUpdateRecursiveCallsPerThread == null) {
                spool$currentBlockUpdateRecursiveCallsPerThread = ThreadLocal.withInitial(() -> 0);
            }
            // SHENANIGANS END
            // ------------------------------ RECURSIVE UPDATE FIX ------------------------------
            int numRecursiveCalls = spool$currentBlockUpdateRecursiveCallsPerThread.get();
            if (numRecursiveCalls >= FixesConfig.limitRecursiveBlockUpdateDepth) {
                final StackOverflowError error = new StackOverflowError(
                    String.format(
                        "Too many recursive block updates (%d) at world %d, block %s (%d, %d, %d) - aborting further block updates",
                        numRecursiveCalls,
                        this.provider.dimensionId,
                        block,
                        x,
                        y,
                        z));
                SpoolLogger.error(error.getMessage(), error);
                int newValue = numRecursiveCalls - 1;
                if (newValue <= 0) spool$currentBlockUpdateRecursiveCallsPerThread.remove();
                else spool$currentBlockUpdateRecursiveCallsPerThread.set(newValue);
                return;
            }
            numRecursiveCalls++;
            spool$currentBlockUpdateRecursiveCallsPerThread.set(numRecursiveCalls);
            // ------------------------------ RECURSIVE UPDATE FIX ------------------------------
        }

        NextTickListEntry entry = new NextTickListEntry(x, y, z, block);
        byte b0 = 0;

        if (ImmediateUpdatesAsync.isLocationImmediateUpdate() && block.getMaterial() != Material.air) {
            if (block.func_149698_L()) {
                b0 = 8;

                if (this.checkChunksExist(
                    entry.xCoord - b0,
                    entry.yCoord - b0,
                    entry.zCoord - b0,
                    entry.xCoord + b0,
                    entry.yCoord + b0,
                    entry.zCoord + b0)) {
                    Block block1 = this.getBlock(entry.xCoord, entry.yCoord, entry.zCoord);

                    if (block1.getMaterial() != Material.air && block1 == entry.func_151351_a()) {
                        block1.updateTick(this, entry.xCoord, entry.yCoord, entry.zCoord, this.rand);
                    }
                }

                if (recursiveUpdateFix) {
                    // ------------------------------ RECURSIVE UPDATE FIX ------------------------------
                    int newValue = spool$currentBlockUpdateRecursiveCallsPerThread.get() - 1;
                    if (newValue <= 0) spool$currentBlockUpdateRecursiveCallsPerThread.remove();
                    else spool$currentBlockUpdateRecursiveCallsPerThread.set(newValue);
                    return;
                    // ------------------------------ RECURSIVE UPDATE FIX ------------------------------
                }
            }

            p_147454_5_ = 1;
        }

        if (this.checkChunksExist(x - b0, y - b0, z - b0, x + b0, y + b0, z + b0)) {
            if (block.getMaterial() != Material.air) {
                entry.setScheduledTime((long) p_147454_5_ + this.worldInfo.getWorldTotalTime());
                entry.setPriority(p_147454_6_);
            }

            this.spool$pendingTickList.add(entry); // Ignored if this block is already scheduled.
        }
        if (recursiveUpdateFix) {
            // ------------------------------ RECURSIVE UPDATE FIX ------------------------------
            int newValue = spool$currentBlockUpdateRecursiveCallsPerThread.get() - 1;
            if (newValue <= 0) spool$currentBlockUpdateRecursiveCallsPerThread.remove();
            else spool$currentBlockUpdateRecursiveCallsPerThread.set(newValue);
            // ------------------------------ RECURSIVE UPDATE FIX ------------------------------
        }
    }

    /**
     * @author BallOfEnergy01
     * @reason Concurrency.
     */
    @Overwrite
    public void func_147446_b(int x, int y, int z, Block p_147446_4_, int p_147446_5_, int p_147446_6_) {
        NextTickListEntry entry = new NextTickListEntry(x, y, z, p_147446_4_);
        entry.setPriority(p_147446_6_);

        if (p_147446_4_.getMaterial() != Material.air) {
            entry.setScheduledTime((long) p_147446_5_ + this.worldInfo.getWorldTotalTime());
        }

        this.spool$pendingTickList.add(entry); // Ignored if this block is already scheduled.
    }
}

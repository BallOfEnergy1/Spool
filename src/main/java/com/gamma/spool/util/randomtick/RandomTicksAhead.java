package com.gamma.spool.util.randomtick;

import java.util.Arrays;

import net.minecraft.world.World;

import com.gamma.spool.config.ThreadsConfig;
import com.gamma.spool.thread.ManagerNames;
import com.gamma.spool.util.concurrent.LookAhead;
import com.gamma.spool.util.distancemk2.TickBatch;

/**
 * Threaded random ticks: many threads find out which blocks need one, right before the chunks are ticked. The blocks
 * are still ticked together with their chunk, by the same thread and in the same order as without this.
 * <p>
 * Every world has one of these, which also keeps the {@link ChunkTick}s so they aren't created every tick.
 */
public final class RandomTicksAhead implements TickBatch.Preparation {

    private static final LookAhead LOOK_AHEAD = new LookAhead(
        ManagerNames.RANDOM_TICKS,
        ThreadsConfig::isRandomTickThreadingEnabled,
        16);

    private final World world;

    private ChunkTick[] ticks = new ChunkTick[64];
    private int count = 0;

    public RandomTicksAhead(World world) {
        this.world = world;
    }

    /** Forgets all chunks of the last tick. */
    public void clear() {
        count = 0;
    }

    /** @param worldSeed has to be another one in every tick */
    public ChunkTick add(int chunkX, int chunkZ, int worldSeed) {
        if (count == ticks.length) ticks = Arrays.copyOf(ticks, count * 2);
        ChunkTick tick = ticks[count];
        if (tick == null) tick = ticks[count] = new ChunkTick();
        count++;
        tick.set(chunkX, chunkZ, worldSeed);
        return tick;
    }

    /** All chunks which were added. Only the first {@link #size} are valid. */
    public ChunkTick[] getAll() {
        return ticks;
    }

    public int size() {
        return count;
    }

    @Override
    public void prepare(Object[] targets, int size) {
        if (!LOOK_AHEAD.isEnabled(world)) return;
        if (LOOK_AHEAD.tryRun(size, i -> ((ChunkTick) targets[i]).lookAhead(world))) BlockChanges.get()
            .start();
    }

    @Override
    public void finish() {
        BlockChanges.get()
            .stop();
    }
}

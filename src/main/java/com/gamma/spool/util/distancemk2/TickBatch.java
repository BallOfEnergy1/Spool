package com.gamma.spool.util.distancemk2;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.profiler.Profiler;
import net.minecraft.world.World;

import org.jetbrains.annotations.Nullable;

import com.gamma.spool.config.ThreadManagerConfig;

/**
 * Runs the phases of a world tick (block updates, chunks, entities, tile entities), split by region. Every world has
 * one, which only the thread ticking the world may use.
 * <p>
 * Targets are only collected by {@link #add}; nothing starts before {@link #run}. That way nothing is ticking while the
 * caller is still looping over the world's lists. {@link #run} must be called without holding any monitor that a target
 * might need, or the tick will deadlock.
 * <p>
 * Threads take whole regions, largest first, as soon as they are done with their last one. The calling thread takes
 * part
 * in this too, so a phase never has to wait for a worker to become available.
 */
public final class TickBatch {

    public enum Phase {

        BLOCK_UPDATES("blockUpdates"),
        CHUNKS("chunks"),
        WEATHER("weather"),
        ENTITIES("entities"),
        TILE_ENTITIES("blockEntities");

        /** Name in the profiler. */
        private final String section;

        Phase(String section) {
            this.section = section;
        }
    }

    /** Waking up another thread isn't worth it for less work than this. */
    private static final long MIN_NANOS_PER_THREAD = 20_000;

    /** How long to keep checking for the other threads to finish, before paying for being woken up by them. */
    private static final long SPIN_NANOS = 20_000;

    private static final class Bucket {

        private int region;
        private Object[] targets = new Object[32];
        private int size = 0;

        private void add(Object target) {
            if (size == targets.length) targets = Arrays.copyOf(targets, size * 2);
            targets[size++] = target;
        }

        private void clear() {
            Arrays.fill(targets, 0, size, null);
            size = 0;
        }
    }

    /** What a thread is ticking right now. */
    private static final class Current {

        private TickBatch batch;
        private int region;
        // The last chunk which was asked for, it's usually the same one again.
        private int lastX, lastZ;
        private boolean lastKnown, lastOwned;
    }

    private static final ThreadLocal<Current> current = ThreadLocal.withInitial(Current::new);

    private record Failure(Object target, Throwable error) {}

    private final World world;
    final RegionMap regions = new RegionMap();

    /** The first {@link #used} are the regions of the current phase, the others are kept to be reused. */
    private Bucket[] buckets = new Bucket[8];
    private int used = 0;
    /** Region to its index in {@link #buckets} plus one. */
    private int[] bucketOfRegion = new int[16];
    /**
     * Targets in chunks which aren't loaded, so they have no region. Ticking these may load them right next to any
     * region,
     * so they have to wait until everything else is done.
     */
    private final Bucket unowned = new Bucket();

    private boolean collecting = false;
    /** Whether targets are being ticked. Those can end up in here again by ticking their world themselves. */
    private volatile boolean running = false;
    /** Whether a chunk was loaded since the regions were updated. It could connect two of them. */
    private volatile boolean chunksLoaded = false;
    // Targets often come in groups from the same chunk.
    private int lastX, lastZ;
    private Bucket last;

    private final double[] nanosPerTarget = new double[Phase.values().length];

    public TickBatch(World world) {
        this.world = world;
    }

    /** Collects a target for the next {@link #run}. Targets in the same region keep their order. */
    public void add(int chunkX, int chunkZ, Object target) {
        if (!collecting) {
            chunksLoaded = false; // Before looking at them, so that none is missed.
            DistanceUtil.updateRegions(world, regions);
            if (bucketOfRegion.length < regions.regionLimit()) bucketOfRegion = new int[regions.regionLimit() * 2];
            collecting = true;
        }
        if (last == null || chunkX != lastX || chunkZ != lastZ) {
            last = bucketFor(regions.regionOf(chunkX, chunkZ));
            lastX = chunkX;
            lastZ = chunkZ;
        }
        last.add(target);
    }

    private Bucket bucketFor(int region) {
        if (region == RegionMap.UNKNOWN) return unowned;
        int index = bucketOfRegion[region] - 1;
        if (index >= 0) return buckets[index];

        if (used == buckets.length) buckets = Arrays.copyOf(buckets, used * 2);
        Bucket bucket = buckets[used];
        if (bucket == null) bucket = buckets[used] = new Bucket();
        bucket.region = region;
        bucketOfRegion[region] = ++used;
        return bucket;
    }

    /** Looks at all targets of a region right before they are ticked, on the thread which ticks them. */
    public interface Preparation {

        /** @param targets only the first {@code size} are valid, and this must not change or keep the array */
        void prepare(Object[] targets, int size);

        /** Called after all of them were ticked, by the same thread. */
        default void finish() {}
    }

    /** Must be called for every chunk which is loaded into this world, from any thread. */
    public void onChunkLoaded() {
        if (!chunksLoaded) chunksLoaded = true;
    }

    /**
     * @return true if this thread is ticking the region of this chunk. If so, no other thread is ticking anything
     *         within
     *         {@link RegionMap#MERGE_RADIUS} chunks of it. Other server threads could still be doing something there.
     */
    public boolean isOwnedByCurrentThread(int chunkX, int chunkZ) {
        if (!running || chunksLoaded) return false;
        Current ticking = current.get();
        if (ticking.batch != this) return false;
        if (!ticking.lastKnown || ticking.lastX != chunkX || ticking.lastZ != chunkZ) {
            ticking.lastOwned = regions.regionOf(chunkX, chunkZ) == ticking.region;
            ticking.lastX = chunkX;
            ticking.lastZ = chunkZ;
            ticking.lastKnown = true;
        }
        return ticking.lastOwned;
    }

    boolean isRunning() {
        return running;
    }

    /** Forgets everything which was collected. */
    void reset() {
        for (int i = 0; i < used; i++) {
            bucketOfRegion[buckets[i].region] = 0;
            buckets[i].clear();
        }
        used = 0;
        unowned.clear();
        last = null;
        collecting = false;
    }

    /**
     * Ticks every collected target and waits for all of them, then handles their errors.
     *
     * @param onError called on the calling thread, with nothing else from this phase running. May throw.
     */
    public <T> void run(Phase phase, Consumer<? super T> tick, BiConsumer<? super T, Throwable> onError) {
        run(phase, null, tick, onError);
    }

    /** @param preparation called for each region, or null */
    @SuppressWarnings("unchecked")
    public <T> void run(Phase phase, @Nullable Preparation preparation, Consumer<? super T> tick,
        BiConsumer<? super T, Throwable> onError) {
        if (!collecting) return;

        // Largest first, so that nobody is left with a large one at the end. The indices aren't used past this point.
        for (int i = 0; i < used; i++) bucketOfRegion[buckets[i].region] = 0;
        if (used > 1) Arrays.sort(buckets, 0, used, (a, b) -> Integer.compare(b.size, a.size));

        int count = 0;
        for (int i = 0; i < used; i++) count += buckets[i].size;

        Run run = new Run(this, phase, preparation, (Consumer<Object>) tick);
        double expected = nanosPerTarget[phase.ordinal()];
        // 0 if it isn't known yet.
        int threads = expected == 0 ? used : (int) Math.min(used, 1 + count * expected / MIN_NANOS_PER_THREAD);
        running = true;
        if (threads > 1) DistanceUtil.help(run, threads - 1);
        run.takeRegions();
        run.await();

        if (count > 0) {
            // Follow increases right away; being too low costs far more than waking up a thread for nothing.
            double measured = (double) run.nanos.get() / count;
            nanosPerTarget[phase.ordinal()] = Math.max(measured, expected * 0.75 + measured * 0.25);
        }

        run.tickAll(unowned);
        running = false;
        reset();
        for (Failure failure : run.failures) onError.accept((T) failure.target, failure.error);
    }

    /**
     * One execution of a phase. A worker which gets to it too late finds no regions left, and never touches a bucket.
     */
    private static final class Run implements Runnable {

        private final TickBatch batch;
        private final Phase phase;
        private final Bucket[] buckets;
        private final int count;
        private final Preparation preparation;
        private final Consumer<Object> tick;
        private final Thread caller = Thread.currentThread();

        private final AtomicInteger next = new AtomicInteger();
        private final AtomicInteger unfinished;
        private final AtomicLong nanos = new AtomicLong();
        private final List<Failure> failures = new ArrayList<>(0);

        private Run(TickBatch batch, Phase phase, Preparation preparation, Consumer<Object> tick) {
            this.batch = batch;
            this.phase = phase;
            this.buckets = batch.buckets;
            this.count = batch.used;
            this.preparation = preparation;
            this.tick = tick;
            this.unfinished = new AtomicInteger(count);
        }

        /** Only used by the workers. */
        @Override
        public void run() {
            if (next.get() >= count) return;
            if (!ThreadManagerConfig.betterTaskProfiling) {
                takeRegions();
                return;
            }
            // The profiler only shows other threads if they have a root section.
            Profiler profiler = batch.world.theProfiler;
            profiler.startSection("root");
            profiler.startSection(phase.section);
            takeRegions();
            profiler.endSection();
            profiler.endSection();
        }

        private void takeRegions() {
            Current ticking = current.get();
            int index;
            while (next.get() < count && (index = next.getAndIncrement()) < count) {
                long start = System.nanoTime();
                ticking.region = buckets[index].region;
                ticking.lastKnown = false;
                ticking.batch = batch;
                if (preparation != null) preparation.prepare(buckets[index].targets, buckets[index].size);
                tickAll(buckets[index]);
                if (preparation != null) preparation.finish();
                ticking.batch = null;
                nanos.addAndGet(System.nanoTime() - start);
                if (unfinished.decrementAndGet() == 0 && Thread.currentThread() != caller) LockSupport.unpark(caller);
            }
        }

        private void tickAll(Bucket bucket) {
            Object[] targets = bucket.targets;
            for (int i = 0, size = bucket.size; i < size; i++) {
                try {
                    tick.accept(targets[i]);
                } catch (Throwable t) {
                    synchronized (failures) {
                        failures.add(new Failure(targets[i], t));
                    }
                }
            }
        }

        private void await() {
            if (unfinished.get() == 0) return;
            boolean interrupted = false;
            long start = System.nanoTime();
            while (unfinished.get() != 0) {
                if (System.nanoTime() - start < SPIN_NANOS) continue;
                LockSupport.park(this);
                if (Thread.interrupted()) interrupted = true; // Leaving early would let the next phase overlap this
                                                              // one.
            }
            if (interrupted) caller.interrupt();
        }
    }
}

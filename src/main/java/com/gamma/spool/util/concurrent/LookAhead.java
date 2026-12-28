package com.gamma.spool.util.concurrent;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

import net.minecraft.world.World;

import org.jetbrains.annotations.Nullable;

import com.gamma.spool.core.SpoolManagerOrchestrator;
import com.gamma.spool.thread.ForkThreadManager;
import com.gamma.spool.thread.ManagerNames;

/**
 * Work which many threads do ahead of time, right before the thread which is ticking (a part of) a world needs the
 * result. That thread waits for all of it, so nothing around it is ticking in the meantime.
 * <p>
 * Everything that changes the world, or that other mods can notice, has to stay in the tick itself. What is done here
 * may only look at the world and remember what it found. The tick then uses that if nothing it depends on has changed,
 * and otherwise does the work itself. That's how everything still happens at the same time and in the same order as in
 * vanilla.
 * <p>
 * To add a threading mode: add its manager to {@link ManagerNames} and {@link SpoolManagerOrchestrator}, its options to
 * {@link com.gamma.spool.config.ThreadsConfig}, and create one of these for it.
 */
public final class LookAhead {

    /** Waking up another thread isn't worth it for less work than this. */
    private static final long MIN_NANOS_PER_THREAD = 50_000;

    /** Going by how long it took before is less exact, so stay away from where it doesn't make a difference. */
    private static final long MIN_NANOS_IF_MEASURED = 4 * MIN_NANOS_PER_THREAD;

    /** After how many times of not being worth it to measure again, because the items could have become slower. */
    private static final int MEASURE_AGAIN_AFTER = 200;

    /** How long to keep checking for the other threads to finish, before paying for being woken up by them. */
    private static final long SPIN_NANOS = 20_000;

    private final ManagerNames managerName;
    private final BooleanSupplier enabled;
    /** How many items a thread takes at once. */
    private final int groupSize;

    /** How long one item takes on average, 0 if it isn't known yet. */
    private volatile double nanosPerItem = 0;
    /** How often it wasn't worth it in a row. It doesn't matter if threads doing this at once miss some. */
    private volatile int skipped = 0;

    public LookAhead(ManagerNames managerName, BooleanSupplier enabled, int groupSize) {
        this.managerName = managerName;
        this.enabled = enabled;
        this.groupSize = groupSize;
    }

    public boolean isEnabled(World world) {
        return !world.isRemote && enabled.getAsBoolean() && getManager() != null;
    }

    @Nullable
    private ForkThreadManager getManager() {
        ForkThreadManager manager = (ForkThreadManager) SpoolManagerOrchestrator.REGISTERED_THREAD_MANAGERS
            .get(managerName);
        return manager == null || manager.isPoolDisabled() || !manager.isStarted() ? null : manager;
    }

    /** @return whether this much work is enough for more than one thread */
    private boolean isWorthIt(int count) {
        if (count < 2) return false;
        double expected = nanosPerItem;
        if (expected == 0 || count * expected >= MIN_NANOS_IF_MEASURED || skipped >= MEASURE_AGAIN_AFTER) return true;
        skipped++;
        return false;
    }

    /**
     * Does the work if it's enough for more than one thread, going by how long it took before.
     *
     * @param task called once for every number below {@code count}, by any thread. If it throws something, then that is
     *             ignored: whoever needs the result has to do the work again, and will get the same error.
     * @return whether it was done
     */
    public boolean tryRun(int count, IntConsumer task) {
        if (!isWorthIt(count)) return false;
        skipped = 0;

        double expected = nanosPerItem;
        long expectedNanos = expected == 0 ? Long.MAX_VALUE
            : Math.max((long) (count * expected), 2 * MIN_NANOS_PER_THREAD);
        long nanos = run(count, expectedNanos, task);
        if (nanos < 0) return false;
        // Follow increases right away; being too low costs far more than waking up a thread for nothing.
        double measured = (double) Math.max(nanos, 1) / count;
        nanosPerItem = Math.max(measured, expected * 0.75 + measured * 0.25);
        return true;
    }

    /**
     * Does the work, if there's enough for more than one thread.
     *
     * @param expectedNanos how long all of it is going to take with one thread
     * @param task          see {@link #tryRun(int, IntConsumer)}
     * @return how long it took all threads together in nanoseconds, or a negative number if it wasn't done
     */
    public long run(int count, long expectedNanos, IntConsumer task) {
        if (count < 2 || expectedNanos < 2 * MIN_NANOS_PER_THREAD) return -1;
        ForkThreadManager manager = getManager();
        if (manager == null) return -1;

        Run run = new Run(count, groupSize, task);
        int groups = (count + groupSize - 1) / groupSize;
        long threads = Math.min(Math.min(groups, expectedNanos / MIN_NANOS_PER_THREAD), manager.getMaxThreads() + 1);
        try {
            for (int i = 1; i < threads; i++) manager.execute(run);
        } catch (RejectedExecutionException e) {
            // The server is stopping, this thread can do all of it.
        }
        run.run();
        run.await();
        return run.nanos.get();
    }

    /** The calling thread takes part in this, so it never has to wait for a thread to become available. */
    private static final class Run implements Runnable {

        private final int count;
        private final int groupSize;
        private final IntConsumer task;
        private final Thread caller = Thread.currentThread();
        private final AtomicInteger next = new AtomicInteger();
        private final AtomicInteger unfinished;
        private final AtomicLong nanos = new AtomicLong();

        private Run(int count, int groupSize, IntConsumer task) {
            this.count = count;
            this.groupSize = groupSize;
            this.task = task;
            this.unfinished = new AtomicInteger(count);
        }

        @Override
        public void run() {
            // A thread which gets to it too late finds nothing left, and touches nothing else.
            if (next.get() >= count) return;
            long start = System.nanoTime();
            int from;
            while (next.get() < count && (from = next.getAndAdd(groupSize)) < count) {
                int to = Math.min(from + groupSize, count);
                for (int i = from; i < to; i++) {
                    try {
                        task.accept(i);
                    } catch (Throwable ignored) {
                        // See above, it's going to happen again where it's reported as usual.
                    }
                }
                long now = System.nanoTime();
                nanos.addAndGet(now - start);
                start = now;
                if (unfinished.addAndGet(from - to) == 0 && Thread.currentThread() != caller)
                    LockSupport.unpark(caller);
            }
        }

        private void await() {
            boolean interrupted = false;
            long start = System.nanoTime();
            while (unfinished.get() != 0) {
                if (System.nanoTime() - start < SPIN_NANOS) continue;
                LockSupport.park(this);
                if (Thread.interrupted()) interrupted = true;
            }
            if (interrupted) caller.interrupt();
        }
    }
}

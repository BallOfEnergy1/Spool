package com.gamma.spool.thread;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntUnaryOperator;

import org.jetbrains.annotations.Nullable;

import com.gamma.spool.config.ThreadManagerConfig;
import com.gamma.spool.core.SpoolLogger;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.ints.IntSets;

/**
 * Balances the load of the keys (dimensions) over the threads.
 * <p>
 * A key has no thread of its own. All keys of a tick go into one queue, the slowest first, and every thread takes the
 * next key once it's done with its last one. The thread which waits for the keys (the server thread) helps instead of
 * only waiting. Threads are only woken up if there is enough work for them, so keys which do next to nothing don't cost
 * anything extra.
 * <p>
 * A key is never executed by two threads at once, as {@link #waitUntilAllTasksDone(boolean)} only returns when
 * everything is done, however long it takes.
 */
public class LBKeyedPoolThreadManager extends KeyedPoolThreadManager {

    /** Waking up a thread is only worth it for more work than this (nanoseconds). */
    private static final long WORTH_A_THREAD = 100_000;

    private final ReentrantLock lock = new ReentrantLock();
    private final Condition work = lock.newCondition();
    private final Condition done = lock.newCondition();

    // Everything below is guarded by the lock, unless noted otherwise.
    private final ArrayDeque<Task> queue = new ArrayDeque<>();
    private final Worker[] workers;
    private int workerCount;
    private int idleWorkers;
    private int running;
    private boolean started;
    private Throwable error;
    private long executing;

    // Only used by the thread which submits the keys.
    private Integer[] lastKeys;
    private KeyTask[] order = new KeyTask[0];
    private int untilSort;

    // Read by other threads (GUI, commands, crash reports).
    private volatile Int2ObjectMap<KeyTask> tasks = new Int2ObjectOpenHashMap<>();

    public LBKeyedPoolThreadManager(String name, int threadLimit) {
        super(name, threadLimit);
        workers = new Worker[threadLimit];
    }

    /**
     * Starts executing the task once for every key. {@link #waitUntilAllTasksDone(boolean)} has to be called before
     * this is called again.
     *
     * @param groupOf keys with the same group are never executed at the same time, or null if there are no groups
     */
    public void executeAll(Integer[] keys, IntConsumer task, @Nullable IntUnaryOperator groupOf) {
        long start = System.nanoTime();
        if (keys != lastKeys) updateKeys(keys);
        if (--untilSort <= 0) {
            untilSort = ThreadManagerConfig.loadBalancerFrequency;
            sort();
        }

        if (isDisabled) {
            for (KeyTask key : order) task.accept(key.key);
            timeOverhead = 0;
            return;
        }

        for (KeyTask key : order) key.task = task;
        Task[] batch = groupOf == null ? order : group(groupOf);
        lock.lock();
        try {
            double load = 0;
            for (Task next : batch) {
                queue.add(next);
                load += next.load;
            }
            // The server thread takes the slowest one, the others are for the workers.
            if (batch.length > 1)
                wakeWorkers((int) Math.min(batch.length - 1, Math.ceil((load - batch[0].load) / WORTH_A_THREAD - 0.5)));
        } finally {
            lock.unlock();
        }
        timeOverhead = System.nanoTime() - start;
    }

    /**
     * Makes sure that somebody works on the queue, even if nobody waits for it.
     */
    public void startWorkers() {
        lock.lock();
        try {
            wakeWorkers(queue.size());
        } finally {
            lock.unlock();
        }
    }

    private void updateKeys(Integer[] keys) {
        Int2ObjectMap<KeyTask> old = tasks;
        Int2ObjectMap<KeyTask> updated = new Int2ObjectOpenHashMap<>(keys.length);
        KeyTask[] newOrder = new KeyTask[keys.length];
        for (int i = 0; i < keys.length; i++) {
            KeyTask key = old.get((int) keys[i]);
            if (key == null) key = new KeyTask(keys[i]);
            updated.put(key.key, key);
            newOrder[i] = key;
        }
        order = newOrder;
        tasks = updated;
        lastKeys = keys;
        untilSort = 0;
    }

    /** Slowest first. This is an insertion sort since the order barely ever changes. */
    private void sort() {
        for (int i = 1; i < order.length; i++) {
            KeyTask key = order[i];
            int j = i - 1;
            for (; j >= 0 && order[j].load < key.load; j--) order[j + 1] = order[j];
            order[j + 1] = key;
        }
    }

    /** Puts all keys of a group into one task. Slowest first, like {@link #order}. */
    private Task[] group(IntUnaryOperator groupOf) {
        Int2ObjectMap<GroupTask> groups = new Int2ObjectOpenHashMap<>();
        List<GroupTask> batch = new ArrayList<>(order.length);
        for (KeyTask key : order) {
            int id = groupOf.applyAsInt(key.key);
            GroupTask group = groups.get(id);
            if (group == null) {
                groups.put(id, group = new GroupTask());
                batch.add(group);
            }
            group.keys.add(key);
            group.load += key.load;
        }
        batch.sort((a, b) -> Double.compare(b.load, a.load));
        return batch.toArray(new Task[0]);
    }

    private void wakeWorkers(int amount) {
        if (!started) return;
        amount = Math.min(amount, workers.length);
        while (workerCount < amount) {
            Worker worker = new Worker("Spool-Dimension-" + workerCount);
            workers[workerCount++] = worker;
            worker.start();
        }
        for (int i = Math.min(amount, idleWorkers); i > 0; i--) work.signal();
    }

    /**
     * Takes and executes a task, needs to be called with the lock held.
     *
     * @param worker whether this is one of the threads of this manager, and not the one which waits for the tasks
     */
    private void executeNext(boolean worker) {
        Task task = queue.poll();
        running++;
        lock.unlock();

        Throwable thrown = null;
        long start = System.nanoTime();
        try {
            // The profiler only shows other threads if they have a root section.
            if (worker && ThreadManagerConfig.betterTaskProfiling) ExecutionTasks.wrapTask(task)
                .run();
            else task.run();
        } catch (Throwable throwable) {
            thrown = throwable;
        }
        long time = System.nanoTime() - start;
        task.finished(time);

        lock.lock();
        running--;
        executing += time;
        if (thrown != null) {
            if (error == null) error = thrown;
            else if (error != thrown) error.addSuppressed(thrown);
        }
        if (running == 0 && queue.isEmpty()) done.signalAll();
    }

    @Override
    public void waitUntilAllTasksDone(boolean timeout) {
        Throwable thrown;
        lock.lock();
        try {
            while (!queue.isEmpty()) executeNext(false);

            long start = System.nanoTime();
            long limit = TimeUnit.MILLISECONDS.toNanos(
                timeout ? ThreadManagerConfig.globalRunningSingleThreadTimeout
                    : ThreadManagerConfig.globalTerminatingSingleThreadTimeout);
            long left = limit;
            boolean interrupted = false;
            while (running > 0 || !queue.isEmpty()) {
                if (!queue.isEmpty()) {
                    executeNext(false); // A task submitted another one.
                    continue;
                }
                if (left <= 0) {
                    // Never continue without them, two threads would tick the same dimension.
                    warnAboutSlowTasks(System.nanoTime() - start);
                    left = limit;
                }
                try {
                    left = done.awaitNanos(left);
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            if (interrupted) Thread.currentThread()
                .interrupt();

            timeWaiting = System.nanoTime() - start;
            timeExecuting = executing;
            executing = 0;
            thrown = error;
            error = null;
        } finally {
            lock.unlock();
        }
        updateTimes();

        // Rethrown as they are, so a crash report still has the details about the world.
        if (thrown instanceof RuntimeException) throw (RuntimeException) thrown;
        if (thrown instanceof Error) throw (Error) thrown;
        if (thrown != null) throw new RuntimeException("Failed execution for task.", thrown);
    }

    private void warnAboutSlowTasks(long waited) {
        for (int i = 0; i < workerCount; i++) {
            Task task = workers[i].current;
            if (task == null) continue;
            StringBuilder builder = new StringBuilder();
            for (StackTraceElement element : workers[i].getStackTrace()) builder.append("\n\tat ")
                .append(element);
            SpoolLogger.warn(
                "Pool ({}) has been waiting for {} for {} ms, it's currently at: {}",
                name,
                task,
                TimeUnit.NANOSECONDS.toMillis(waited),
                builder);
        }
    }

    // Tasks without a key, or a single key.

    private void submit(Runnable runnable) {
        if (isDisabled) {
            runnable.run();
            return;
        }
        lock.lock();
        try {
            queue.add(new SingleTask(runnable));
            wakeWorkers(1);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void execute(int threadKey, Runnable task) {
        if (threadKey == MAIN_THREAD_KEY) task.run();
        else submit(task);
    }

    @Override
    public <A> void execute(int threadKey, Consumer<A> task, A arg1) {
        execute(threadKey, () -> task.accept(arg1));
    }

    @Override
    public <A, B> void execute(int threadKey, BiConsumer<A, B> task, final A arg1, final B arg2) {
        execute(threadKey, () -> task.accept(arg1, arg2));
    }

    // Keys can always be executed, there is nothing to add or remove.

    @Override
    public void addKeyedThread(int threadKey, String name) {}

    @Override
    public void removeKeyedThread(int threadKey) {}

    @Override
    public IntSet getKeys() {
        return tasks.keySet();
    }

    @Override
    public IntSet getMappedKeys() {
        return IntSets.EMPTY_SET;
    }

    @Override
    public IntSet getAllKeys() {
        return tasks.keySet();
    }

    /**
     * @return how long the key usually takes, in milliseconds.
     */
    public double getLoadFactorForKey(int key) {
        KeyTask task = tasks.get(key);
        return task == null ? 0 : task.load / 1000000d;
    }

    @Override
    public int getNumThreads() {
        return workerCount;
    }

    @Override
    public Optional<Throwable> getPendingExceptionIfAny() {
        return Optional.empty(); // Errors are thrown while waiting.
    }

    @Override
    public boolean isStarted() {
        return started;
    }

    @Override
    public void startPool() {
        lock.lock();
        try {
            if (started) throw new IllegalStateException("Pool already started (" + this.getName() + ")!");
            SpoolLogger.debug("Starting pool ({}) with up to {} threads.", this.getName(), workers.length);
            started = true;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void terminatePool() {
        Worker[] stopped;
        lock.lock();
        try {
            if (!started) return;
            started = false;
            queue.clear();
            stopped = Arrays.copyOf(workers, workerCount);
            Arrays.fill(workers, null);
            for (Worker worker : stopped) worker.stopped = true;
            workerCount = 0;
            work.signalAll();
        } finally {
            lock.unlock();
        }

        long end = System.nanoTime()
            + TimeUnit.MILLISECONDS.toNanos(ThreadManagerConfig.globalTerminatingSingleThreadTimeout);
        try {
            for (Worker worker : stopped) {
                worker.join(Math.max(1, TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime())));
                if (worker.isAlive()) worker.interrupt();
            }
        } catch (InterruptedException e) {
            throw new RuntimeException("Pool termination interrupted: " + e.getMessage());
        }
        lastKeys = null;
        order = new KeyTask[0];
        tasks = new Int2ObjectOpenHashMap<>();
    }

    private final class Worker extends Thread {

        /** Only for the warning about slow tasks. */
        volatile Task current;
        /** Guarded by the lock. */
        boolean stopped;

        Worker(String name) {
            super(name);
            setDaemon(true);
        }

        @Override
        public void run() {
            lock.lock();
            try {
                while (!stopped) {
                    if (queue.isEmpty()) {
                        idleWorkers++;
                        try {
                            work.await();
                        } catch (InterruptedException ignored) {
                            // A mod interrupted the thread, there is no reason to stop because of that.
                        } finally {
                            idleWorkers--;
                        }
                    } else {
                        current = queue.peek();
                        executeNext(true);
                        current = null;
                    }
                }
            } finally {
                lock.unlock();
            }
        }
    }

    private abstract static class Task implements Runnable {

        /** How long this usually takes in nanoseconds. */
        volatile double load;

        void finished(long time) {}
    }

    private static final class SingleTask extends Task {

        private final Runnable runnable;

        SingleTask(Runnable runnable) {
            this.runnable = runnable;
        }

        @Override
        public void run() {
            runnable.run();
        }

        @Override
        public String toString() {
            return "a task";
        }
    }

    /** One for every key, which are reused every tick. */
    private static final class KeyTask extends Task {

        final int key;
        IntConsumer task;

        KeyTask(int key) {
            this.key = key;
        }

        @Override
        public void run() {
            task.accept(key);
        }

        /** The load goes up at once, and down slowly. */
        @Override
        void finished(long time) {
            load = Math.max(time, load + (time - load) * 0.1);
        }

        @Override
        public String toString() {
            return "key " + key;
        }
    }

    /** Keys which must not be executed at the same time, so they are executed one after another. */
    private static final class GroupTask extends Task {

        final List<KeyTask> keys = new ArrayList<>(2);

        @Override
        public void run() {
            for (KeyTask key : keys) {
                long start = System.nanoTime();
                key.run();
                key.finished(System.nanoTime() - start);
            }
        }

        @Override
        public String toString() {
            return keys.toString();
        }
    }
}

package com.gamma.spool.util;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import org.jetbrains.annotations.Nullable;

import com.gamma.spool.core.SpoolCompat;

/**
 * Protects the light updates of one world. Threads which can't reach the same blocks can share it, everything else has
 * to be alone.
 * <p>
 * Setting a block locks its chunk and then the light, while a light update can need the lock of a chunk. If two threads
 * do that in the same chunk they would wait for each other forever, so {@link #lock} gives up after some time. All that
 * can happen without the lock is a wrong light value, if the other thread is changing the light of the same blocks.
 */
public final class LightLock {

    private static final long TIMEOUT_MILLIS = 10;

    private static final class State {

        /** Same size as the one in World. */
        private final int[] updateList = new int[32768];
        private boolean gaveUp = false;
        /** The lock which this thread keeps between {@link #beginShared} and {@link #endShared}. */
        private LightLock kept = null;
    }

    private static final ThreadLocal<State> state = ThreadLocal.withInitial(State::new);

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    /** @return this thread's replacement for the array which vanilla shares between all light updates of a world. */
    public static int[] getUpdateList() {
        return state.get().updateList;
    }

    /**
     * These replace the light engine by one with a single queue per world, so there nothing can be shared or skipped.
     */
    private static boolean isStrict() {
        return SpoolCompat.isModLoadedFast(SpoolCompat.CompatibleMods.ARCHAICFIX)
            || SpoolCompat.isModLoadedFast(SpoolCompat.CompatibleMods.SUPERNOVA);
    }

    /** Keeps the shared lock for many light updates, if it's free. Should not be kept for long, others wait for it. */
    public void beginShared() {
        State state = LightLock.state.get();
        if (state.kept == null && !isStrict() && tryLock(lock.readLock(), 0)) state.kept = this;
    }

    public void endShared() {
        State state = LightLock.state.get();
        if (state.kept != this) return;
        state.kept = null;
        lock.readLock()
            .unlock();
    }

    /**
     * @param shared whether no other thread which does the same can reach these blocks
     * @return the lock to unlock afterwards, or null if there is nothing to unlock
     */
    @Nullable
    public Lock lock(boolean shared) {
        State state = LightLock.state.get();
        if (state.kept == this) {
            if (shared) return null;
            endShared();
        }
        if (isStrict()) {
            lock.writeLock()
                .lock();
            return lock.writeLock();
        }

        // Going from the shared lock to the other one would wait for itself.
        Lock target = shared || lock.getReadHoldCount() > 0 ? lock.readLock() : lock.writeLock();
        if (tryLock(target, 0)) {
            state.gaveUp = false;
            return target;
        }

        // One block often causes hundreds of light updates. If the other thread is waiting for this one, it does so
        // until
        // all of them are done, so don't wait again for each. Only try, until that works.
        if (state.gaveUp) return null;
        if (tryLock(target, TIMEOUT_MILLIS)) return target;
        state.gaveUp = true;
        return null;
    }

    /** Unlike {@link Lock#tryLock()}, this doesn't get ahead of a thread which is waiting to be alone. */
    private static boolean tryLock(Lock lock, long millis) {
        try {
            return lock.tryLock(millis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread()
                .interrupt();
            return false;
        }
    }
}

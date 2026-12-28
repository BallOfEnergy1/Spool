package com.gamma.spool.util;

import java.util.ArrayDeque;

import com.gamma.spool.core.SpoolCompat;
import com.gamma.spool.core.SpoolLogger;

/**
 * Replaces Minecraft's IntCache with one for every thread.
 * <p>
 * All arrays are given back at once when something starts to generate biomes. With only one cache that includes the
 * ones
 * which are still used by another thread, so two dimensions (or regions) would write into the same arrays and generate
 * the wrong terrain.
 */
public final class ThreadIntCache {

    private static final int SMALL = 256;

    private static final ThreadLocal<ThreadIntCache> CACHE = ThreadLocal.withInitial(ThreadIntCache::new);

    private final Arrays small = new Arrays(SMALL);
    private final Arrays large = new Arrays(SMALL);

    private ThreadIntCache() {}

    /**
     * @return if Hodgepodge replaces the cache already, with one that never gives back arrays which are still used.
     *         That's not the default.
     */
    public static boolean isReplacedByHodgepodge() {
        if (!SpoolCompat.isModLoadedFast(SpoolCompat.CompatibleMods.HODGEPODGE)) return false;
        try {
            return Class.forName("com.mitchej123.hodgepodge.config.SpeedupsConfig")
                .getField("fastIntCache")
                .getBoolean(null);
        } catch (ReflectiveOperationException | LinkageError e) {
            SpoolLogger.warn("Unable to find out if Hodgepodge replaces the IntCache, assuming that it doesn't.");
            return false;
        }
    }

    public static int[] get(int size) {
        ThreadIntCache cache = CACHE.get();
        return (size <= SMALL ? cache.small : cache.large).get(size);
    }

    public static void reset() {
        ThreadIntCache cache = CACHE.get();
        cache.small.reset();
        cache.large.reset();
    }

    private static final class Arrays {

        private final ArrayDeque<int[]> free = new ArrayDeque<>();
        private final ArrayDeque<int[]> used = new ArrayDeque<>();
        private int size;

        Arrays(int size) {
            this.size = size;
        }

        int[] get(int minSize) {
            if (minSize > size) {
                size = minSize;
                free.clear();
                used.clear();
            }
            int[] array = free.pollLast();
            if (array == null) array = new int[size];
            used.addLast(array);
            return array;
        }

        void reset() {
            free.pollLast(); // Slowly gets rid of arrays which aren't needed anymore, as vanilla does.
            for (int[] array; (array = used.pollLast()) != null;) free.addLast(array);
        }
    }
}

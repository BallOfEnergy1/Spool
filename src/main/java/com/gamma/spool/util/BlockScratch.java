package com.gamma.spool.util;

import java.util.HashSet;
import java.util.Set;

/**
 * Some blocks remember things in their fields while they update. There is only one instance of every block, so all
 * threads would share that and break each other's updates. These are the same fields, but one set for every thread.
 */
public final class BlockScratch {

    private BlockScratch() {}

    public static final class RedstoneWire {

        /** False while a wire looks for power from anything else than wires. */
        public boolean providesPower = true;
        public final Set<Object> updates = new HashSet<>();
    }

    public static final class Liquid {

        public int adjacentSources;
        public final boolean[] optimalDirections = new boolean[4];
        public final int[] flowCosts = new int[4];
    }

    public static final class Stairs {

        public boolean rayTracing;
        public int part;
    }

    /** True while a furnace is replaced by its other state, it shouldn't drop its items then. */
    public static final ThreadLocal<Boolean> KEEP_FURNACE_ITEMS = ThreadLocal.withInitial(() -> false);

    /** Vanilla's leaf decay, this is the size it uses. */
    public static final ThreadLocal<int[]> LEAF_DECAY = ThreadLocal.withInitial(() -> new int[32 * 32 * 32]);

    /** GTNHLib's leaf decay. */
    public static final ThreadLocal<boolean[]> BFS_VISITED = new ThreadLocal<>();
    public static final ThreadLocal<int[]> BFS_QUEUE = new ThreadLocal<>();
}

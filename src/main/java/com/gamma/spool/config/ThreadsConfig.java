package com.gamma.spool.config;

import com.gtnewhorizon.gtnhlib.config.Config;

@Config(modid = "spool")
@Config.RequiresMcRestart
@Config.Comment("Spool's general threading config. This holds settings about threading types and numbers of threads.")
public class ThreadsConfig {

    @Config.Ignore
    private static final int MAX_DISTANCE_THREADS = 64;

    @Config.Comment("Enables Spool's distance-based threading options. This is only really effective for servers where players are spread out large distances.")
    @Config.DefaultBoolean(true)
    @Config.Name("Enable distance-based threading?")
    public static boolean enableDistanceThreading;

    @Config.Comment("Enables Spool's dimension-based threading options. This is the simplest and most stable form of threading.")
    @Config.DefaultBoolean(true)
    @Config.Name("Enable dimension-based threading?")
    public static boolean enableDimensionThreading;

    @Config.Comment("Searches for the paths of mobs with multiple threads, right before the mobs are ticked. Mobs behave the same as without it, as everything else they do stays in their own tick.")
    @Config.DefaultBoolean(true)
    @Config.Name("Enable threaded entity AI?")
    public static boolean enableThreadedEntityAI;

    @Config.Comment("Finds the blocks which need a random tick (crops, leaves, grass, etc.) with multiple threads, right before the chunks are ticked. The blocks are still ticked by the usual thread and in the usual order. This also helps when all players are in the same place.")
    @Config.DefaultBoolean(true)
    @Config.Name("Enable threaded random ticks?")
    public static boolean enableThreadedRandomTicks;

    @Config.Comment("Maximum number of threads to use for distance-based threading (only used when distance-based threading is enabled). 0 chooses it by the number of processors.")
    @Config.DefaultInt(0)
    @Config.Name("# Distance-based threads (0 = automatic)")
    @Config.RangeInt(min = 0, max = MAX_DISTANCE_THREADS)
    public static int distanceMaxThreads;

    @Config.Comment("Maximum number of threads to use for dimension processing (only used when experimental threading is disabled).")
    @Config.DefaultInt(4)
    @Config.Name("# Dimension threads")
    @Config.RangeInt(min = 1, max = 64)
    public static int dimensionMaxThreads;

    @Config.Comment("Maximum number of threads to use for entity AI threading.")
    @Config.DefaultInt(4)
    @Config.Name("# Entity AI threads")
    @Config.RangeInt(min = 1, max = 16)
    public static int entityAIMaxThreads;

    @Config.Comment("Maximum number of threads to use for random tick threading.")
    @Config.DefaultInt(4)
    @Config.Name("# Random tick threads")
    @Config.RangeInt(min = 1, max = 16)
    public static int randomTickMaxThreads;

    public static boolean isDistanceThreadingEnabled() {
        return enableDistanceThreading && getDistanceThreads() >= 1;
    }

    /** @return the configured number of threads, or the one for this computer if it's set to automatic. */
    public static int getDistanceThreads() {
        if (distanceMaxThreads > 0) return distanceMaxThreads;
        // One for every logical processor was the fastest from 2 cores with 4 threads up to 16 cores with 32 threads.
        return Math.min(
            Runtime.getRuntime()
                .availableProcessors(),
            MAX_DISTANCE_THREADS);
    }

    public static boolean isEntityAIThreadingEnabled() {
        return enableThreadedEntityAI && entityAIMaxThreads >= 1;
    }

    public static boolean isRandomTickThreadingEnabled() {
        return enableThreadedRandomTicks && randomTickMaxThreads >= 1;
    }

    public static boolean isDimensionThreadingEnabled() {
        return enableDimensionThreading && dimensionMaxThreads >= 1;
    }
}

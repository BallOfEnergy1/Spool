package com.gamma.spool.config;

import com.gtnewhorizon.gtnhlib.config.Config;

@Config(modid = "spool", category = "Concurrency")
@Config.Comment("Spool's world concurrency config.")
@Config.RequiresMcRestart
public class ConcurrentConfig {

    // Now always enabled.
    // @Config.Comment("Enables world concurrency. This option can break a LOT of mods that attempt to modify/mixin core
    // Minecraft classes, though this option greatly increases performance and allows for threaded/concurrent world
    // access.")
    // @Config.DefaultBoolean(true)
    // @Config.Name("Enable concurrent world?")
    // public static boolean enableConcurrentWorldAccess;

    @Config.Comment("When enabled, replaces Minecraft's IntCache with one for every thread. Without this, multiple threads generating terrain (dimension, distance or async) will generate wrong biomes and crash. This has no effect if Hodgepodge's fastIntCache is enabled.")
    @Config.DefaultBoolean(true)
    @Config.Name("Remove IntCache?")
    public static boolean removeIntCache;
}

package com.gamma.spool.config;

import com.gtnewhorizon.gtnhlib.config.Config;

@Config(modid = "spool", category = "Distance Threading")
@Config.Comment("Spool's distance threading config. This config is only used when the distance threading option is enabled.")
public class DistanceThreadingConfig {

    @Config.Comment("Distance (in chunks) up to which two players always share a thread."
        + " Set to 0 to use twice the view distance. Lower values than that have no effect.")
    @Config.DefaultInt(0)
    @Config.Name("Chunk distance limit")
    @Config.RangeInt(min = 0)
    public static int threadChunkDistance;
}

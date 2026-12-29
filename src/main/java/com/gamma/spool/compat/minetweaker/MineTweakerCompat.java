package com.gamma.spool.compat.minetweaker;

import com.gamma.spool.core.SpoolLogger;

/** Only use this if MineTweaker (CraftTweaker) is loaded. */
public class MineTweakerCompat {

    /**
     * MineTweaker makes its list of entities when the first mob dies, which can happen in many threads at once. Nothing
     * changes the list afterwards, so that just has to happen before anything is ticking.
     */
    public static void fillEntityDefinitions() {
        try {
            Object game = Class.forName("minetweaker.MineTweakerAPI")
                .getField("game")
                .get(null);
            Class.forName("minetweaker.api.game.IGame")
                .getMethod("getEntities")
                .invoke(game);
        } catch (ReflectiveOperationException | LinkageError e) {
            SpoolLogger.warn("Could not prepare MineTweaker's list of entities: {}", e.toString());
        }
    }
}

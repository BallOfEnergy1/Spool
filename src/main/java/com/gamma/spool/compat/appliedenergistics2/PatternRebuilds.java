package com.gamma.spool.compat.appliedenergistics2;

import java.util.HashSet;
import java.util.Set;

import appeng.me.cache.CraftingGridCache;

/**
 * AE2 can pause rebuilding the crafting patterns while a network changes, and catches up on it afterwards. This always
 * starts and ends in the same method, so every thread gets its own: a shared counter could get stuck above 0, and then
 * no network would ever update its patterns again.
 */
public final class PatternRebuilds {

    private static final ThreadLocal<PatternRebuilds> CURRENT = ThreadLocal.withInitial(PatternRebuilds::new);

    public final Set<CraftingGridCache> needed = new HashSet<>();
    public int paused = 0;

    private PatternRebuilds() {}

    public static PatternRebuilds get() {
        return CURRENT.get();
    }
}

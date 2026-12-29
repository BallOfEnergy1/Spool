package com.gamma.spool.mixin.compat.appliedenergistics2;

import java.util.Set;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gamma.spool.compat.appliedenergistics2.PatternRebuilds;

import appeng.me.cache.CraftingGridCache;

/** @see PatternRebuilds */
@Mixin(value = CraftingGridCache.class, remap = false)
public abstract class CraftingGridCacheMixin {

    @Shadow
    protected abstract void updatePatterns();

    /**
     * @author BallOfEnergy01
     * @reason Concurrency.
     */
    @Overwrite
    public static void pauseRebuilds() {
        PatternRebuilds.get().paused++;
    }

    /**
     * @author BallOfEnergy01
     * @reason Concurrency.
     */
    @Overwrite
    public static void unpauseRebuilds() {
        PatternRebuilds rebuilds = PatternRebuilds.get();
        rebuilds.paused--;
        if (rebuilds.paused != 0 || rebuilds.needed.isEmpty()) return;

        // Updating the patterns can pause this again.
        CraftingGridCache[] needed = rebuilds.needed.toArray(new CraftingGridCache[0]);
        rebuilds.needed.clear();
        for (CraftingGridCache cache : needed) ((CraftingGridCacheMixin) (Object) cache).updatePatterns();
    }

    @Redirect(
        method = "updatePatterns",
        at = @At(
            value = "FIELD",
            opcode = Opcodes.GETSTATIC,
            target = "Lappeng/me/cache/CraftingGridCache;pauseRebuilds:I"))
    private int spool$getPaused() {
        return PatternRebuilds.get().paused;
    }

    @Redirect(
        method = "updatePatterns",
        at = @At(
            value = "FIELD",
            opcode = Opcodes.GETSTATIC,
            target = "Lappeng/me/cache/CraftingGridCache;rebuildNeeded:Ljava/util/Set;"))
    private Set<CraftingGridCache> spool$getNeeded() {
        return PatternRebuilds.get().needed;
    }
}

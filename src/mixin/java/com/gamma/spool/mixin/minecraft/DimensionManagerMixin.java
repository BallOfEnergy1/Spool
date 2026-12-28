package com.gamma.spool.mixin.minecraft;

import java.util.ArrayList;

import net.minecraftforge.common.DimensionManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = DimensionManager.class, remap = false)
public abstract class DimensionManagerMixin {

    @Unique
    private static final Object spool$initLock = new Object();

    /**
     * Two dimensions which need the same unloaded dimension would both create a world for it.
     */
    @Inject(method = "initDimension", at = @At("HEAD"), cancellable = true)
    private static void initDimensionHead(int dim, CallbackInfo ci) {
        if (Thread.holdsLock(spool$initLock)) return; // Called from below.

        boolean missing = DimensionManager.getWorld(dim) == null;
        synchronized (spool$initLock) {
            if (!missing || DimensionManager.getWorld(dim) == null) DimensionManager.initDimension(dim);
        }
        ci.cancel();
    }

    @Redirect(
        method = "unloadWorld",
        at = @At(value = "INVOKE", target = "Ljava/util/ArrayList;add(Ljava/lang/Object;)Z"))
    private static boolean queueUnload(ArrayList<Object> queue, Object id) {
        synchronized (queue) {
            return queue.add(id);
        }
    }
}

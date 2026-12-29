package com.gamma.spool.mixin.compat.appliedenergistics2;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.spool.compat.appliedenergistics2.NetworkLinks;
import com.gamma.spool.util.distancemk2.WorldLinks;

import appeng.me.cluster.implementations.QuantumCluster;

/** @see NetworkLinks#afterTick */
@Mixin(value = QuantumCluster.class, remap = false)
public abstract class QuantumClusterMixin {

    @Shadow
    private boolean isDestroyed;

    @Shadow
    public abstract void updateStatus(boolean updateGrid);

    @Unique
    private volatile boolean spool$waiting;

    @Inject(method = "updateStatus", at = @At("HEAD"), cancellable = true)
    private void spool$connectAfterTick(boolean updateGrid, CallbackInfo ci) {
        // Disconnecting is safe at any time, as both sides are still linked until the next tick.
        if (isDestroyed || !WorldLinks.isTicking()) return;
        ci.cancel();
        if (spool$waiting) return;
        spool$waiting = true;
        NetworkLinks.afterTick(() -> {
            spool$waiting = false;
            if (!isDestroyed) updateStatus(updateGrid);
        });
    }
}

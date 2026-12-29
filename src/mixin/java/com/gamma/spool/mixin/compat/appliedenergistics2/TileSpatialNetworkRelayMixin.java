package com.gamma.spool.mixin.compat.appliedenergistics2;

import net.minecraft.tileentity.TileEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.spool.compat.appliedenergistics2.NetworkLinks;
import com.gamma.spool.util.distancemk2.WorldLinks;

import appeng.tile.spatial.TileSpatialNetworkRelay;

/** @see NetworkLinks#afterTick */
@Mixin(value = TileSpatialNetworkRelay.class, remap = false)
public abstract class TileSpatialNetworkRelayMixin {

    @Shadow
    public abstract void updateStatus();

    @Unique
    private volatile boolean spool$waiting;

    @Inject(method = "updateStatus", at = @At("HEAD"), cancellable = true)
    private void spool$connectAfterTick(CallbackInfo ci) {
        if (!WorldLinks.isTicking()) return;
        ci.cancel();
        if (spool$waiting) return;
        spool$waiting = true;
        NetworkLinks.afterTick(() -> {
            spool$waiting = false;
            if (NetworkLinks.isLoaded((TileEntity) (Object) this)) updateStatus();
        });
    }
}

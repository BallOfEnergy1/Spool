package com.gamma.spool.mixin.compat.ae2stuff;

import net.bdew.ae2stuff.machines.wireless.TileWireless;
import net.minecraft.tileentity.TileEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gamma.spool.compat.appliedenergistics2.NetworkLinks;
import com.gamma.spool.core.SpoolLogger;
import com.gamma.spool.util.distancemk2.WorldLinks;

import appeng.api.networking.IGridConnection;

/** @see NetworkLinks#afterTick */
@Mixin(value = TileWireless.class, remap = false)
public abstract class TileWirelessMixin {

    @Shadow
    public abstract IGridConnection connection();

    @Shadow
    public abstract boolean setupConnection();

    @Shadow
    public abstract void doUnlink();

    @Unique
    private volatile boolean spool$waiting;

    /** While ticking, this is only called to restore the connection after the chunk was loaded. */
    @Inject(method = "setupConnection", at = @At("HEAD"), cancellable = true)
    private void spool$connectAfterTick(CallbackInfoReturnable<Boolean> cir) {
        if (!WorldLinks.isTicking()) return;
        cir.setReturnValue(false);
        if (spool$waiting) return;
        spool$waiting = true;
        NetworkLinks.afterTick(() -> {
            spool$waiting = false;
            if (connection() != null || !NetworkLinks.isLoaded((TileEntity) (Object) this)) return;
            try {
                setupConnection();
            } catch (Exception e) {
                // The same as AE2 Stuff does.
                SpoolLogger.warn("Failed setting up a wireless link of AE2 Stuff.", e);
                doUnlink();
            }
        });
    }
}

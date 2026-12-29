package com.gamma.spool.mixin.compat.appliedenergistics2;

import java.util.Set;

import net.minecraft.tileentity.TileEntity;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.spool.compat.appliedenergistics2.NetworkLinks;
import com.gamma.spool.util.distancemk2.WorldLinks;

import appeng.api.util.DimensionalCoord;
import appeng.tile.networking.TileWirelessBase;

/** @see NetworkLinks#afterTick */
@Mixin(value = TileWirelessBase.class, remap = false)
public abstract class TileWirelessBaseMixin {

    @Shadow
    @Final
    private Set<DimensionalCoord> locList;

    @Shadow
    public abstract void onTick();

    @Unique
    private volatile boolean spool$waiting;

    /** This restores the connections after the chunk was loaded. */
    @Inject(method = "onTick", at = @At("HEAD"), cancellable = true)
    private void spool$connectAfterTick(CallbackInfo ci) {
        if (locList.isEmpty() || !WorldLinks.isTicking()) return;
        ci.cancel();
        if (spool$waiting) return;
        spool$waiting = true;
        NetworkLinks.afterTick(() -> {
            spool$waiting = false;
            if (NetworkLinks.isLoaded((TileEntity) (Object) this)) onTick();
        });
    }
}

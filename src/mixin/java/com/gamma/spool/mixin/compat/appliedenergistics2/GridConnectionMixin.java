package com.gamma.spool.mixin.compat.appliedenergistics2;

import net.minecraftforge.common.util.ForgeDirection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.spool.compat.appliedenergistics2.NetworkLinks;
import com.gamma.spool.util.distancemk2.WorldLinks;

import appeng.api.networking.IGridNode;
import appeng.me.GridConnection;

/**
 * Every connection of a network is one of these. It's also destroyed when one of its nodes is, so when a block is
 * broken
 * or its chunk is unloaded.
 */
@Mixin(value = GridConnection.class, remap = false)
public abstract class GridConnectionMixin {

    @Unique
    private WorldLinks.Link spool$link;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void spool$onConnected(IGridNode a, IGridNode b, ForgeDirection direction, CallbackInfo ci) {
        if (direction != null && direction != ForgeDirection.UNKNOWN) return; // Next to each other.
        spool$link = NetworkLinks.create(this, a, b);
        if (spool$link != null) WorldLinks.add(spool$link);
    }

    @Inject(method = "destroy", at = @At("RETURN"))
    private void spool$onDestroyed(CallbackInfo ci) {
        if (spool$link == null) return;
        WorldLinks.remove(spool$link);
        spool$link = null;
    }
}

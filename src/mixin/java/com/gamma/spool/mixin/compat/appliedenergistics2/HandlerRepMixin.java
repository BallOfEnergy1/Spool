package com.gamma.spool.mixin.compat.appliedenergistics2;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.tile.AEBaseTile;

/** New tile entities of all threads wait here until the end of the tick. */
@Mixin(targets = "appeng.hooks.TickHandler$HandlerRep", remap = false)
public abstract class HandlerRepMixin {

    @Shadow
    private Queue<AEBaseTile> tiles;

    @Inject(method = { "<init>()V", "clear" }, at = @At("RETURN"))
    private void spool$replaceQueue(CallbackInfo ci) {
        tiles = new ConcurrentLinkedQueue<>();
    }
}

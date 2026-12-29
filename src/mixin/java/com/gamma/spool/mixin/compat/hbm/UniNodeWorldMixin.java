package com.gamma.spool.mixin.compat.hbm;

import java.util.HashMap;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.spool.util.concurrent.OrderedConcurrentMap;
import com.hbm.uninos.UniNodespace;

/** Machines look for nodes all the time, so this must not need a lock. The order decides how networks are joined. */
@SuppressWarnings("rawtypes")
@Mixin(value = UniNodespace.UniNodeWorld.class, remap = false)
public abstract class UniNodeWorldMixin {

    @Shadow
    public HashMap nodes;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void spool$onInit(CallbackInfo ci) {
        nodes = new OrderedConcurrentMap<>();
    }
}

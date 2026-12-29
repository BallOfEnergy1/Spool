package com.gamma.spool.mixin.compat.appliedenergistics2;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** @see NetworkEventBusMixin */
@SuppressWarnings("rawtypes")
@Mixin(targets = "appeng.me.NetworkEventBus$MENetworkEventInfo", remap = false)
public abstract class MENetworkEventInfoMixin {

    @Shadow
    @Final
    @Mutable
    private List methods;

    @Inject(method = "<init>(Lappeng/me/NetworkEventBus;)V", at = @At("RETURN"))
    private void spool$onInit(CallbackInfo ci) {
        methods = new CopyOnWriteArrayList();
    }
}

package com.gamma.spool.mixin.compat.appliedenergistics2;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.api.features.ILocatable;
import appeng.core.features.registries.LocatableRegistry;

/** Quantum bridges and security terminals of all networks are removed from this when their chunks are unloaded. */
@Mixin(value = LocatableRegistry.class, remap = false)
public abstract class LocatableRegistryMixin {

    @Shadow
    @Final
    @Mutable
    private Map<Long, ILocatable> set;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void spool$onInit(CallbackInfo ci) {
        set = new ConcurrentHashMap<>(set);
    }
}

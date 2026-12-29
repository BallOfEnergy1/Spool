package com.gamma.spool.mixin.compat.appliedenergistics2;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.google.common.collect.Multimap;
import com.google.common.collect.Multimaps;

import appeng.api.networking.IGridNode;
import appeng.spatial.SpatialEntangledRegistry;

/** Relays of all spatial dimensions are removed from this when their chunks are unloaded. */
@Mixin(value = SpatialEntangledRegistry.class, remap = false)
public abstract class SpatialEntangledRegistryMixin {

    @Shadow
    @Final
    @Mutable
    private static Multimap<Integer, IGridNode> DIM_TO_GRID_SLAVES;

    @Inject(method = "<clinit>", at = @At("RETURN"))
    private static void spool$onClassInit(CallbackInfo ci) {
        DIM_TO_GRID_SLAVES = Multimaps.synchronizedMultimap(DIM_TO_GRID_SLAVES);
    }
}

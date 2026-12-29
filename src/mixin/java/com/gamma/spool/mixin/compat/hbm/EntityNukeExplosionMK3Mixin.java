package com.gamma.spool.mixin.compat.hbm;

import java.util.HashMap;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.spool.util.concurrent.ConcurrentHashMapAdapter;
import com.hbm.entity.logic.EntityNukeExplosionMK3;

/** Field disturbers add themselves to this while they tick. */
@Mixin(value = EntityNukeExplosionMK3.class, remap = false)
public abstract class EntityNukeExplosionMK3Mixin {

    @Shadow
    public static HashMap<EntityNukeExplosionMK3.ATEntry, Long> at;

    @Inject(method = "<clinit>", at = @At("RETURN"))
    private static void spool$onClassInit(CallbackInfo ci) {
        at = new ConcurrentHashMapAdapter<>();
    }
}

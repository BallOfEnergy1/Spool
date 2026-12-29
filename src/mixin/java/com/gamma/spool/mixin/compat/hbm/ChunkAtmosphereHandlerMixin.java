package com.gamma.spool.mixin.compat.hbm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraftforge.event.world.WorldEvent;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.spool.util.concurrent.ConcurrentHashMapAdapter;
import com.hbm.handler.atmosphere.ChunkAtmosphereHandler;

/** One handler has the air of all dimensions, which many machines and all living entities use. */
@SuppressWarnings({ "rawtypes", "unchecked" })
@Mixin(value = ChunkAtmosphereHandler.class, remap = false)
public abstract class ChunkAtmosphereHandlerMixin {

    @Shadow
    private HashMap worldBlobs;

    @Shadow
    private static List explosions;

    @Shadow
    private static HashMap growthMap;

    @Inject(method = "<clinit>", at = @At("RETURN"))
    private static void spool$onClassInit(CallbackInfo ci) {
        explosions = Collections.synchronizedList(new ArrayList<>());
        growthMap = new ConcurrentHashMapAdapter<>();
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void spool$onInit(CallbackInfo ci) {
        worldBlobs = new ConcurrentHashMapAdapter<>();
    }

    /**
     * @author BallOfEnergy01
     * @reason Concurrency.
     */
    @Overwrite
    public void receiveWorldLoad(WorldEvent.Load event) {
        if (event.world.isRemote) return;
        worldBlobs.put(event.world.provider.dimensionId, new ConcurrentHashMapAdapter<>());
        growthMap.put(event.world.provider.dimensionId, new ConcurrentLinkedQueue<>());
    }
}

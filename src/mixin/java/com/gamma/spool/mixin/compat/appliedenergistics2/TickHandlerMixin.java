package com.gamma.spool.mixin.compat.appliedenergistics2;

import java.util.Queue;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.hooks.TickHandler;
import appeng.util.IWorldCallable;

@Mixin(value = TickHandler.class, remap = false)
public abstract class TickHandlerMixin {

    @Shadow
    @Final
    @Mutable
    private Queue<IWorldCallable<?>> serverQueue;

    /** Even reading changes this type of map, so every access needs the lock. */
    @Shadow
    @Final
    private WeakHashMap<World, Queue<IWorldCallable<?>>> callQueue;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void spool$onInit(CallbackInfo ci) {
        serverQueue = new ConcurrentLinkedQueue<>();
    }

    /**
     * @author BallOfEnergy01
     * @reason Concurrency.
     */
    @Overwrite
    public void addCallable(World w, IWorldCallable<?> c) {
        if (w == null) {
            serverQueue.add(c);
            return;
        }
        synchronized (callQueue) {
            callQueue.computeIfAbsent(w, k -> new ConcurrentLinkedQueue<>())
                .add(c);
        }
    }

    @Redirect(
        method = "onTick",
        at = @At(value = "INVOKE", target = "Ljava/util/WeakHashMap;get(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object spool$getQueue(WeakHashMap<?, ?> map, Object world) {
        // noinspection SynchronizationOnLocalVariableOrMethodParameter
        synchronized (map) {
            return map.get(world);
        }
    }

    @Redirect(
        method = "unloadWorld",
        at = @At(value = "INVOKE", target = "Ljava/util/WeakHashMap;remove(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object spool$removeQueue(WeakHashMap<?, ?> map, Object world) {
        // noinspection SynchronizationOnLocalVariableOrMethodParameter
        synchronized (map) {
            return map.remove(world);
        }
    }
}

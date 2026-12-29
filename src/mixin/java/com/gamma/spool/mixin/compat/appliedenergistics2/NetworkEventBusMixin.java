package com.gamma.spool.mixin.compat.appliedenergistics2;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.spool.api.annotations.Synchronize;

import appeng.me.NetworkEventBus;

/**
 * Classes are added to this the first time they join a network, while other networks are posting events. Every network
 * has its own bus, but they all share these maps.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
@Mixin(value = NetworkEventBus.class, remap = false)
public abstract class NetworkEventBusMixin {

    @Shadow
    @Final
    @Mutable
    private static Map EVENTS;

    /** Nobody may continue with a class which another thread is still adding. */
    @Shadow
    @Synchronize(lock = "spool$lockReadClass")
    abstract void readClass(Class listAs, Class c);

    @Unique
    private static final ReentrantLock spool$readClassLock = new ReentrantLock();

    @Unique
    private Lock spool$lockReadClass(Class listAs, Class c) {
        spool$readClassLock.lock();
        return spool$readClassLock;
    }

    @Inject(method = "<clinit>", at = @At("RETURN"))
    private static void spool$onClassInit(CallbackInfo ci) {
        EVENTS = new ConcurrentHashMap<>();
    }

    @Redirect(
        method = "readClass",
        at = @At(
            value = "INVOKE",
            target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"))
    private Object spool$createSubscribers(Map events, Object event, Function original) {
        return events.computeIfAbsent(event, k -> new ConcurrentHashMap<>());
    }
}

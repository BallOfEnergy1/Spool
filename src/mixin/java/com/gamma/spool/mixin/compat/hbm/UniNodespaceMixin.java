package com.gamma.spool.mixin.compat.hbm;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.spool.api.annotations.Synchronize;
import com.hbm.uninos.GenNode;
import com.hbm.uninos.UniNodespace;

/**
 * Every cable and pipe has a node in this. They are created and removed by the regions, but the networks are only
 * updated by the server thread while nothing is ticking.
 */
@SuppressWarnings("rawtypes")
@Mixin(value = UniNodespace.class, remap = false)
public abstract class UniNodespaceMixin {

    @Shadow
    public static Map worlds;

    @Shadow
    public static Set activeNodeNets;

    @Unique
    private static final ReentrantLock spool$createLock = new ReentrantLock();

    @Inject(method = "<clinit>", at = @At("RETURN"))
    private static void spool$onClassInit(CallbackInfo ci) {
        worlds = new ConcurrentHashMap<>();
        activeNodeNets = ConcurrentHashMap.newKeySet();
    }

    /** Two threads could both add the same world. */
    @Shadow
    @Synchronize(lock = "spool$lockForCreate")
    public static void createNode(World world, GenNode node) {
        throw new AssertionError();
    }

    @Unique
    private static Lock spool$lockForCreate(World world, GenNode node) {
        spool$createLock.lock();
        return spool$createLock;
    }
}

package com.gamma.spool.mixin.compat.hbm;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import com.gamma.spool.api.annotations.Synchronize;
import com.hbm.tileentity.network.RTTYSystem;

/** Numbers which are sent on the same channel are added up, which has to be done by one thread after the other. */
@Mixin(value = RTTYSystem.class, remap = false)
public abstract class RTTYSystemMixin {

    @Unique
    private static final ReentrantLock spool$broadcastLock = new ReentrantLock();

    @Shadow
    @Synchronize(lock = "spool$lockBroadcast")
    public static void broadcast(World world, String channelName, Object signal) {
        throw new AssertionError();
    }

    @Unique
    private static Lock spool$lockBroadcast(World world, String channelName, Object signal) {
        spool$broadcastLock.lock();
        return spool$broadcastLock;
    }
}

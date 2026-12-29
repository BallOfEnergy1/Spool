package com.gamma.spool.mixin.compat.hbm;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import com.gamma.spool.api.annotations.Synchronize;
import com.hbm.tileentity.network.RequestNetwork;
import com.hbm.tileentity.network.TileEntityRequestNetwork;
import com.hbm.util.HashedSet;

/** The waypoints of drones, every one of them only uses this once per second. */
@Mixin(value = TileEntityRequestNetwork.class, remap = false)
public abstract class TileEntityRequestNetworkMixin {

    @Unique
    private static final ReentrantLock spool$waypointLock = new ReentrantLock();

    @Shadow
    @Synchronize(lock = "spool$lockForPush")
    public static void push(World world, RequestNetwork.PathNode node) {
        throw new AssertionError();
    }

    @Shadow
    @Synchronize(lock = "spool$lockForNodes")
    public static HashedSet<RequestNetwork.PathNode> getAllLocalNodes(World world, int x, int z, int range) {
        throw new AssertionError();
    }

    @Unique
    private static Lock spool$lockForPush(World world, RequestNetwork.PathNode node) {
        spool$waypointLock.lock();
        return spool$waypointLock;
    }

    @Unique
    private static Lock spool$lockForNodes(World world, int x, int z, int range) {
        spool$waypointLock.lock();
        return spool$waypointLock;
    }
}

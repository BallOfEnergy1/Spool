package com.gamma.spool.mixin.compat.hbm;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import com.gamma.spool.api.annotations.Synchronize;
import com.hbm.handler.neutron.NeutronNode;
import com.hbm.handler.neutron.NeutronNodeWorld;
import com.hbm.util.fauxpointtwelve.BlockPos;

/** Reactors and piles of all regions share these, see {@link StreamWorldMixin} for the content of a world. */
@Mixin(value = NeutronNodeWorld.class, remap = false)
public abstract class NeutronNodeWorldMixin {

    @Unique
    private static final ReentrantLock spool$worldsLock = new ReentrantLock();

    @Shadow
    @Synchronize(lock = "spool$lockForGet")
    public static NeutronNode getNode(World world, BlockPos pos) {
        throw new AssertionError();
    }

    @Shadow
    @Synchronize(lock = "spool$lockForRemove")
    public static void removeNode(World world, BlockPos pos) {
        throw new AssertionError();
    }

    @Shadow
    @Synchronize(lock = "spool$lockForWorld")
    public static NeutronNodeWorld.StreamWorld getOrAddWorld(World world) {
        throw new AssertionError();
    }

    @Unique
    private static Lock spool$lockForGet(World world, BlockPos pos) {
        spool$worldsLock.lock();
        return spool$worldsLock;
    }

    @Unique
    private static Lock spool$lockForRemove(World world, BlockPos pos) {
        spool$worldsLock.lock();
        return spool$worldsLock;
    }

    @Unique
    private static Lock spool$lockForWorld(World world) {
        spool$worldsLock.lock();
        return spool$worldsLock;
    }
}

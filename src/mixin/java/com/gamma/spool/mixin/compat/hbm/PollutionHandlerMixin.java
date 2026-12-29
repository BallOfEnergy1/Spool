package com.gamma.spool.mixin.compat.hbm;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import com.gamma.spool.api.annotations.Synchronize;
import com.hbm.handler.pollution.PollutionHandler;

/** Without this, pollution could also get lost when two machines add some to the same area. */
@Mixin(value = PollutionHandler.class, remap = false)
public abstract class PollutionHandlerMixin {

    @Unique
    private static final ReentrantLock spool$pollutionLock = new ReentrantLock();

    @Shadow
    @Synchronize(lock = "spool$lockForChange")
    public static void incrementPollution(World world, int x, int y, int z, PollutionHandler.PollutionType type,
        float amount) {
        throw new AssertionError();
    }

    @Shadow
    @Synchronize(lock = "spool$lockForChange")
    public static void setPollution(World world, int x, int y, int z, PollutionHandler.PollutionType type,
        float amount) {
        throw new AssertionError();
    }

    @Shadow
    @Synchronize(lock = "spool$lockForGet")
    public static float getPollution(World world, int x, int y, int z, PollutionHandler.PollutionType type) {
        throw new AssertionError();
    }

    @Shadow
    @Synchronize(lock = "spool$lockForData")
    public static PollutionHandler.PollutionData getPollutionData(World world, int x, int y, int z) {
        throw new AssertionError();
    }

    @Unique
    private static Lock spool$lockForChange(World world, int x, int y, int z, PollutionHandler.PollutionType type,
        float amount) {
        spool$pollutionLock.lock();
        return spool$pollutionLock;
    }

    @Unique
    private static Lock spool$lockForGet(World world, int x, int y, int z, PollutionHandler.PollutionType type) {
        spool$pollutionLock.lock();
        return spool$pollutionLock;
    }

    @Unique
    private static Lock spool$lockForData(World world, int x, int y, int z) {
        spool$pollutionLock.lock();
        return spool$pollutionLock;
    }
}

package com.gamma.spool.mixin.compat.hbm;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.hbm.util.Compat;
import com.hbm.util.Tuple;

import api.hbm.tile.ILoadedTile;

/**
 * HBM looks tile entities up with one key which it changes every time. With more threads, a machine could get the tile
 * entity from a completely different position.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
@Mixin(value = ILoadedTile.TileAccessCache.class, remap = false)
public abstract class TileAccessCacheMixin {

    @Shadow
    public static Map<Tuple.Quartet, ILoadedTile.TileAccessCache> cache;

    @Shadow
    public static int NULL_CACHE;

    @Shadow
    public static int NONNULL_CACHE;

    @Inject(method = "<clinit>", at = @At("RETURN"))
    private static void spool$onClassInit(CallbackInfo ci) {
        cache = new ConcurrentHashMap<>();
    }

    /**
     * @author BallOfEnergy01
     * @reason Concurrency.
     */
    @Overwrite
    public static TileEntity getTileOrCache(World world, int x, int y, int z) {
        Tuple.Quartet key = new Tuple.Quartet(x, y, z, world.provider.dimensionId);
        ILoadedTile.TileAccessCache cached = cache.get(key);
        if (cached != null && !cached.hasExpired(world.getTotalWorldTime())) return cached.tile;

        TileEntity tile = Compat.getTileStandard(world, x, y, z);
        cache.put(
            key,
            new ILoadedTile.TileAccessCache(
                tile,
                world.getTotalWorldTime() + (tile == null ? NULL_CACHE : NONNULL_CACHE)));
        return tile;
    }
}

package com.gamma.spool.mixin.minecraft;

import net.minecraft.world.biome.BiomeCache;
import net.minecraft.world.biome.WorldChunkManager;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.gamma.spool.api.annotations.Synchronize;

/**
 * Uses the same lock as the {@link WorldChunkManager}, since both of them call each other.
 */
@Mixin(BiomeCache.class)
public abstract class BiomeCacheMixin {

    @Shadow
    @Final
    private WorldChunkManager chunkManager;

    @Shadow
    @Synchronize(
        on = "Lnet/minecraft/world/biome/BiomeCache;chunkManager:Lnet/minecraft/world/biome/WorldChunkManager;")
    public abstract BiomeCache.Block getBiomeCacheBlock(int x, int z);

    @Shadow
    @Synchronize(
        on = "Lnet/minecraft/world/biome/BiomeCache;chunkManager:Lnet/minecraft/world/biome/WorldChunkManager;")
    public abstract void cleanupCache();
}

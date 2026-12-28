package com.gamma.spool.mixin.minecraft;

import java.util.List;
import java.util.Random;

import net.minecraft.world.ChunkPosition;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.biome.WorldChunkManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.gamma.spool.api.annotations.Synchronize;

/**
 * The layers which generate the biomes remember their current position, so only one thread can use them. Every
 * dimension
 * has its own. {@link BiomeCacheMixin} uses the same lock.
 */
@Mixin(WorldChunkManager.class)
public abstract class WorldChunkManagerMixin {

    @Shadow
    @Synchronize(on = "this")
    public abstract float[] getRainfall(float[] listToReuse, int x, int z, int width, int length);

    @Shadow
    @Synchronize(on = "this")
    public abstract BiomeGenBase[] getBiomesForGeneration(BiomeGenBase[] biomes, int x, int z, int width, int length);

    @Shadow
    @Synchronize(on = "this")
    public abstract BiomeGenBase[] getBiomeGenAt(BiomeGenBase[] biomes, int x, int z, int width, int length,
        boolean cache);

    @Shadow
    @Synchronize(on = "this")
    public abstract boolean areBiomesViable(int x, int z, int radius, List<BiomeGenBase> biomes);

    @Shadow
    @Synchronize(on = "this")
    public abstract ChunkPosition findBiomePosition(int x, int z, int radius, List<BiomeGenBase> biomes, Random random);
}

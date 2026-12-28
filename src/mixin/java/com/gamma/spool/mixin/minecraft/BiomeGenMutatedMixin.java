package com.gamma.spool.mixin.minecraft;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.biome.BiomeGenMutated;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(BiomeGenMutated.class)
public abstract class BiomeGenMutatedMixin {

    /** The same as in {@link ChunkProviderGenerateMixin}, but for the biome which this one is based on. */
    @Redirect(
        method = "genTerrainBlocks",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/biome/BiomeGenBase;genTerrainBlocks(Lnet/minecraft/world/World;Ljava/util/Random;[Lnet/minecraft/block/Block;[BIID)V"))
    private void genTerrainBlocks(BiomeGenBase biome, World world, Random random, Block[] blocks, byte[] metadata,
        int x, int z, double noise) {
        synchronized (biome) {
            biome.genTerrainBlocks(world, random, blocks, metadata, x, z, noise);
        }
    }
}

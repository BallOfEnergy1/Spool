package com.gamma.spool.mixin.minecraft;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.gen.ChunkProviderGenerate;

import org.spongepowered.asm.lib.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gamma.spool.async.ImmediateFallAsync;
import com.llamalad7.mixinextras.sugar.Local;

@Mixin(ChunkProviderGenerate.class)
public abstract class ChunkProviderGenerateMixin {

    @Shadow
    private World worldObj;

    @Redirect(
        method = "populate",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockFalling;fallInstantly:Z",
            opcode = Opcodes.PUTSTATIC))
    private void redirectFallInstantly(boolean value, @Local(argsOnly = true, ordinal = 0) int x,
        @Local(argsOnly = true, ordinal = 1) int z) {
        if (value) ImmediateFallAsync.addImmediateFall(worldObj, x >> 4, z >> 4);
        else ImmediateFallAsync.removeImmediateFall(worldObj, x >> 4, z >> 4);
    }

    /**
     * Some biomes choose their surface in here and remember it in their fields, and biomes are shared by all
     * dimensions.
     */
    @Redirect(
        method = "replaceBlocksForBiome",
        remap = false,
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/biome/BiomeGenBase;genTerrainBlocks(Lnet/minecraft/world/World;Ljava/util/Random;[Lnet/minecraft/block/Block;[BIID)V",
            remap = true))
    private void genTerrainBlocks(BiomeGenBase biome, World world, Random random, Block[] blocks, byte[] metadata,
        int x, int z, double noise) {
        synchronized (biome) {
            biome.genTerrainBlocks(world, random, blocks, metadata, x, z, noise);
        }
    }
}

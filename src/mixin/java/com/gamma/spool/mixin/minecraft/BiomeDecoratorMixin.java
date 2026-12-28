package com.gamma.spool.mixin.minecraft;

import java.util.Random;

import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeDecorator;
import net.minecraft.world.biome.BiomeGenBase;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.gamma.spool.api.annotations.Synchronize;

/**
 * Every biome only has one decorator, which is shared by all dimensions with this biome. It throws "Already
 * decorating!!" if two of them use it at once.
 */
@Mixin(BiomeDecorator.class)
public abstract class BiomeDecoratorMixin {

    @Shadow
    @Synchronize(on = "this")
    public abstract void decorateChunk(World world, Random random, BiomeGenBase biome, int x, int z);
}

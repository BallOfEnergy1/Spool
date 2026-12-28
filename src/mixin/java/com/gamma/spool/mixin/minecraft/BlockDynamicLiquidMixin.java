package com.gamma.spool.mixin.minecraft;

import net.minecraft.block.BlockDynamicLiquid;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gamma.spool.util.BlockScratch;

@Mixin(BlockDynamicLiquid.class)
public abstract class BlockDynamicLiquidMixin {

    @Unique
    private final ThreadLocal<BlockScratch.Liquid> spool$scratch = ThreadLocal.withInitial(BlockScratch.Liquid::new);

    @Redirect(
        method = { "updateTick", "func_149810_a" },
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockDynamicLiquid;field_149815_a:I",
            opcode = Opcodes.PUTFIELD))
    private void setAdjacentSources(BlockDynamicLiquid instance, int value) {
        spool$scratch.get().adjacentSources = value;
    }

    @Redirect(
        method = { "updateTick", "func_149810_a" },
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockDynamicLiquid;field_149815_a:I",
            opcode = Opcodes.GETFIELD))
    private int getAdjacentSources(BlockDynamicLiquid instance) {
        return spool$scratch.get().adjacentSources;
    }

    @Redirect(
        method = "func_149808_o",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockDynamicLiquid;field_149814_b:[Z",
            opcode = Opcodes.GETFIELD))
    private boolean[] getOptimalDirections(BlockDynamicLiquid instance) {
        return spool$scratch.get().optimalDirections;
    }

    @Redirect(
        method = "func_149808_o",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockDynamicLiquid;field_149816_M:[I",
            opcode = Opcodes.GETFIELD))
    private int[] getFlowCosts(BlockDynamicLiquid instance) {
        return spool$scratch.get().flowCosts;
    }
}

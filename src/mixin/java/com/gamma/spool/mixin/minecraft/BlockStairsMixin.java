package com.gamma.spool.mixin.minecraft;

import net.minecraft.block.BlockStairs;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gamma.spool.util.BlockScratch;

@Mixin(BlockStairs.class)
public abstract class BlockStairsMixin {

    @Unique
    private final ThreadLocal<BlockScratch.Stairs> spool$scratch = ThreadLocal.withInitial(BlockScratch.Stairs::new);

    @Redirect(
        method = "collisionRayTrace",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockStairs;field_150152_N:Z",
            opcode = Opcodes.PUTFIELD))
    private void setRayTracing(BlockStairs instance, boolean value) {
        spool$scratch.get().rayTracing = value;
    }

    @Redirect(
        method = "setBlockBoundsBasedOnState",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockStairs;field_150152_N:Z",
            opcode = Opcodes.GETFIELD))
    private boolean getRayTracing(BlockStairs instance) {
        return spool$scratch.get().rayTracing;
    }

    @Redirect(
        method = "collisionRayTrace",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockStairs;field_150153_O:I",
            opcode = Opcodes.PUTFIELD))
    private void setPart(BlockStairs instance, int value) {
        spool$scratch.get().part = value;
    }

    @Redirect(
        method = "setBlockBoundsBasedOnState",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockStairs;field_150153_O:I",
            opcode = Opcodes.GETFIELD))
    private int getPart(BlockStairs instance) {
        return spool$scratch.get().part;
    }
}

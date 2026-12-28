package com.gamma.spool.mixin.minecraft;

import net.minecraft.block.BlockLeaves;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gamma.spool.util.BlockScratch;

@Mixin(BlockLeaves.class)
public abstract class BlockLeavesMixin {

    @Redirect(
        method = "updateTick",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockLeaves;field_150128_a:[I",
            opcode = Opcodes.GETFIELD))
    private int[] getDecayArray(BlockLeaves instance) {
        return BlockScratch.LEAF_DECAY.get();
    }
}

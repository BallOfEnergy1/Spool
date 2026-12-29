package com.gamma.spool.mixin.minecraft;

import net.minecraft.block.BlockFurnace;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gamma.spool.util.BlockScratch;

@Mixin(BlockFurnace.class)
public abstract class BlockFurnaceMixin {

    @Redirect(
        method = "updateFurnaceBlockState",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockFurnace;field_149934_M:Z",
            opcode = Opcodes.PUTSTATIC))
    private static void setKeepItems(boolean value) {
        BlockScratch.setFlag(value, BlockScratch.KEEP_FURNACE_ITEMS, false);
    }

    @Redirect(
        method = "breakBlock",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockFurnace;field_149934_M:Z",
            opcode = Opcodes.GETSTATIC))
    private boolean getKeepItems() {
        return BlockScratch.getFlag(BlockScratch.KEEP_FURNACE_ITEMS, false);
    }
}

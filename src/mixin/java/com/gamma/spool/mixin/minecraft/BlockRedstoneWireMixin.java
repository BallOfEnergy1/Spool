package com.gamma.spool.mixin.minecraft;

import java.util.Set;

import net.minecraft.block.BlockRedstoneWire;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gamma.spool.util.BlockScratch;

@Mixin(BlockRedstoneWire.class)
public abstract class BlockRedstoneWireMixin {

    @Unique
    private final ThreadLocal<BlockScratch.RedstoneWire> spool$scratch = ThreadLocal
        .withInitial(BlockScratch.RedstoneWire::new);

    @Redirect(
        method = "func_150175_a",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockRedstoneWire;field_150181_a:Z",
            opcode = Opcodes.PUTFIELD))
    private void setProvidesPower(BlockRedstoneWire instance, boolean value) {
        spool$scratch.get().providesPower = value;
    }

    @Redirect(
        method = { "isProvidingStrongPower", "isProvidingWeakPower", "canProvidePower" },
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockRedstoneWire;field_150181_a:Z",
            opcode = Opcodes.GETFIELD))
    private boolean getProvidesPower(BlockRedstoneWire instance) {
        return spool$scratch.get().providesPower;
    }

    @Redirect(
        method = { "func_150177_e", "func_150175_a" },
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/block/BlockRedstoneWire;field_150179_b:Ljava/util/Set;",
            opcode = Opcodes.GETFIELD))
    private Set<Object> getUpdates(BlockRedstoneWire instance) {
        return spool$scratch.get().updates;
    }
}

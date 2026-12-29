package com.gamma.spool.mixin.compat.hbm;

import java.util.HashSet;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gamma.spool.compat.hbm.RBMKMeltdown;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKBase;

/** @see RBMKMeltdown */
@SuppressWarnings("rawtypes")
@Mixin(value = TileEntityRBMKBase.class, remap = false)
public abstract class TileEntityRBMKBaseMixin {

    @Redirect(
        method = { "meltdown", "getFF" },
        at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC, target = "columns:Ljava/util/HashSet;"))
    private HashSet spool$getColumns() {
        return RBMKMeltdown.get().columns;
    }

    @Redirect(
        method = "meltdown",
        at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC, target = "pipes:Ljava/util/HashSet;"))
    private HashSet spool$getPipes() {
        return RBMKMeltdown.get().pipes;
    }
}

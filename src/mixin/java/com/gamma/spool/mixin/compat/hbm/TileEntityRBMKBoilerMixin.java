package com.gamma.spool.mixin.compat.hbm;

import java.util.HashSet;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gamma.spool.compat.hbm.RBMKMeltdown;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKBoiler;

/** @see RBMKMeltdown */
@SuppressWarnings("rawtypes")
@Mixin(value = TileEntityRBMKBoiler.class, remap = false)
public abstract class TileEntityRBMKBoilerMixin {

    @Redirect(
        method = "onMelt",
        at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC, target = "pipes:Ljava/util/HashSet;"))
    private HashSet spool$getPipes() {
        return RBMKMeltdown.get().pipes;
    }
}

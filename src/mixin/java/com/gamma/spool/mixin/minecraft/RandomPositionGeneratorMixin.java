package com.gamma.spool.mixin.minecraft;

import net.minecraft.entity.ai.RandomPositionGenerator;
import net.minecraft.util.Vec3;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(RandomPositionGenerator.class)
public abstract class RandomPositionGeneratorMixin {

    /** Vanilla has a single one, so mobs in other regions or dimensions would send each other the wrong way. */
    @Unique
    private static final ThreadLocal<Vec3> spool$direction = ThreadLocal
        .withInitial(() -> Vec3.createVectorHelper(0, 0, 0));

    @Redirect(
        method = { "findRandomTargetBlockTowards", "findRandomTargetBlockAwayFrom" },
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/entity/ai/RandomPositionGenerator;staticVector:Lnet/minecraft/util/Vec3;",
            opcode = Opcodes.GETSTATIC))
    private static Vec3 getDirection() {
        return spool$direction.get();
    }
}

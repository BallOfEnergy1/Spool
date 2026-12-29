package com.gamma.spool.mixin.compat.appliedenergistics2;

import net.minecraft.item.crafting.IRecipe;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import appeng.util.Platform;

/** AE2 checks if the last recipe matches, and then reads it again, when it could already be another thread's recipe. */
@Mixin(value = Platform.class, remap = false)
public abstract class PlatformMixin {

    @Unique
    private static final ThreadLocal<IRecipe> spool$lastUsedRecipe = new ThreadLocal<>();

    @Redirect(
        method = "findMatchingRecipe",
        at = @At(
            value = "FIELD",
            opcode = Opcodes.GETSTATIC,
            target = "Lappeng/util/Platform;lastUsedRecipe:Lnet/minecraft/item/crafting/IRecipe;"))
    private static IRecipe spool$getLastUsedRecipe() {
        return spool$lastUsedRecipe.get();
    }

    @Redirect(
        method = "findMatchingRecipe",
        at = @At(
            value = "FIELD",
            opcode = Opcodes.PUTSTATIC,
            target = "Lappeng/util/Platform;lastUsedRecipe:Lnet/minecraft/item/crafting/IRecipe;"))
    private static void spool$setLastUsedRecipe(IRecipe recipe) {
        spool$lastUsedRecipe.set(recipe);
    }
}

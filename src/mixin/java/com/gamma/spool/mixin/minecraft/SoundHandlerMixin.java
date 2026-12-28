package com.gamma.spool.mixin.minecraft;

import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.audio.SoundManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(SoundHandler.class)
public abstract class SoundHandlerMixin {

    @Redirect(
        method = "update",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/audio/SoundManager;updateAllSounds()V"))
    private void wrapUpdateAllSounds(SoundManager instance) {
        synchronized (instance.sndHandler) {
            instance.updateAllSounds();
        }
    }
}

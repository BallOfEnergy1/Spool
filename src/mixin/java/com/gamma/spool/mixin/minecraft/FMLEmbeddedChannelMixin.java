package com.gamma.spool.mixin.minecraft;

import net.minecraft.network.Packet;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.gamma.spool.api.annotations.Synchronize;

import cpw.mods.fml.common.network.FMLEmbeddedChannel;

/** @see FMLNetworkHandlerMixin */
@Mixin(value = FMLEmbeddedChannel.class, remap = false)
public abstract class FMLEmbeddedChannelMixin {

    @Shadow
    @Synchronize(on = "this")
    public abstract Packet generatePacketFrom(Object object);
}

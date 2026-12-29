package com.gamma.spool.mixin.minecraft;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.Packet;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.gamma.spool.api.annotations.Synchronize;

import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;

/**
 * The channels of mods have the same problem as the one of FML (see {@link FMLNetworkHandlerMixin}). They also keep the
 * receiver in an attribute, so without a lock a packet could go to the receiver of another thread's packet.
 * <p>
 * Every mod has its own wrapper, and only threads which send packets of the same mod wait for each other.
 */
@Mixin(value = SimpleNetworkWrapper.class, remap = false)
public abstract class SimpleNetworkWrapperMixin {

    @Shadow
    @Synchronize(on = "this")
    public abstract Packet getPacketFrom(IMessage message);

    @Shadow
    @Synchronize(on = "this")
    public abstract void sendToAll(IMessage message);

    @Shadow
    @Synchronize(on = "this")
    public abstract void sendTo(IMessage message, EntityPlayerMP player);

    @Shadow
    @Synchronize(on = "this")
    public abstract void sendToAllAround(IMessage message, NetworkRegistry.TargetPoint point);

    @Shadow
    @Synchronize(on = "this")
    public abstract void sendToDimension(IMessage message, int dimensionId);
}

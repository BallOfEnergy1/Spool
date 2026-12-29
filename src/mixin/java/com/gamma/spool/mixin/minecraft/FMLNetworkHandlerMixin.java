package com.gamma.spool.mixin.minecraft;

import java.util.EnumMap;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.Packet;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import cpw.mods.fml.common.network.FMLEmbeddedChannel;
import cpw.mods.fml.common.network.FMLOutboundHandler;
import cpw.mods.fml.common.network.internal.FMLMessage;
import cpw.mods.fml.common.network.internal.FMLNetworkHandler;
import cpw.mods.fml.common.network.internal.FMLProxyPacket;
import cpw.mods.fml.common.network.internal.FMLRuntimeCodec;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.Attribute;

/**
 * FML sends all of its packets through one embedded channel, which isn't made for more than one thread: when several
 * threads write at once it loses track of its buffer, and never returns a packet again.
 */
@Mixin(value = FMLNetworkHandler.class, remap = false)
public abstract class FMLNetworkHandlerMixin {

    @Shadow
    private static EnumMap<Side, FMLEmbeddedChannel> channelPair;

    /** The one in FML's channel does the same, writing with it doesn't change anything in it. */
    @Unique
    private static final FMLRuntimeCodec spool$codec = new FMLRuntimeCodec();
    /** The number of {@link FMLMessage.EntitySpawnMessage} in the codec. */
    @Unique
    private static final int spool$ENTITY_SPAWN_MESSAGE = 2;

    /**
     * Makes the same packet as the channel would, without using it. No lock is needed for this, which also means that
     * mods can do anything they like while they write their spawn data.
     */
    @Redirect(
        method = "getEntitySpawningPacket",
        at = @At(
            value = "INVOKE",
            target = "Lcpw/mods/fml/common/network/FMLEmbeddedChannel;generatePacketFrom(Ljava/lang/Object;)Lnet/minecraft/network/Packet;",
            remap = false))
    private static Packet spool$createSpawnPacket(FMLEmbeddedChannel channel, Object message) throws Exception {
        ByteBuf buffer = Unpooled.buffer();
        buffer.writeByte(spool$ENTITY_SPAWN_MESSAGE);
        spool$codec.encodeInto(null, (FMLMessage) message, buffer);
        return new FMLProxyPacket(buffer, "FML");
    }

    /**
     * @author BallOfEnergy01
     * @reason Concurrency. The channel keeps the receiving player in an attribute while sending.
     */
    @Overwrite
    public static void makeEntitySpawnAdjustment(Entity entity, EntityPlayerMP player, int serverX, int serverY,
        int serverZ) {
        spool$sendTo(player, new FMLMessage.EntityAdjustMessage(entity, serverX, serverY, serverZ));
    }

    /** Done by {@link #spool$sendOpenGui}, together with sending. */
    @Redirect(
        method = "openGui",
        at = @At(value = "INVOKE", target = "Lio/netty/util/Attribute;set(Ljava/lang/Object;)V", remap = false))
    private static void spool$skipAttribute(Attribute<Object> attribute, Object value) {}

    @Redirect(
        method = "openGui",
        at = @At(
            value = "INVOKE",
            target = "Lio/netty/channel/embedded/EmbeddedChannel;writeOutbound([Ljava/lang/Object;)Z",
            remap = false))
    private static boolean spool$sendOpenGui(EmbeddedChannel channel, Object[] messages, EntityPlayer entityPlayer,
        Object mod, int modGuiId, World world, int x, int y, int z) {
        return spool$sendTo((EntityPlayerMP) entityPlayer, messages);
    }

    @Unique
    private static boolean spool$sendTo(EntityPlayerMP player, Object... messages) {
        FMLEmbeddedChannel channel = channelPair.get(Side.SERVER);
        // Same lock as `FMLEmbeddedChannel.generatePacketFrom`.
        // noinspection SynchronizationOnLocalVariableOrMethodParameter
        synchronized (channel) {
            channel.attr(FMLOutboundHandler.FML_MESSAGETARGET)
                .set(FMLOutboundHandler.OutboundTarget.PLAYER);
            channel.attr(FMLOutboundHandler.FML_MESSAGETARGETARGS)
                .set(player);
            return channel.writeOutbound(messages);
        }
    }
}

package com.gamma.spool.mixin.compat.hodgepodge;

import java.io.IOException;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;

import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import com.mitchej123.hodgepodge.config.SpeedupsConfig;
import com.mitchej123.hodgepodge.hax.TileEntityDescriptionBatcher;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;

/**
 * Hodgepodge writes the tile entity updates of all players through one static buffer, which breaks when players are
 * ticked by different threads.
 */
@Mixin(value = TileEntityDescriptionBatcher.class, remap = false)
public abstract class TileEntityDescriptionBatcherMixin {

    @Shadow
    @Final
    private static Logger LOGGER;

    @Shadow
    @Final
    private static Map<EntityPlayerMP, ByteBuf> pendingPackets;

    @Shadow
    @Final
    private static int MAX_BYTES_PER_PACKET;

    @Shadow
    private static void send(EntityPlayerMP player, ByteBuf buffer) {
        throw new AssertionError();
    }

    @Unique
    private static final ThreadLocal<PacketBuffer> spool$buffer = ThreadLocal
        .withInitial(() -> new PacketBuffer(Unpooled.buffer()));

    @Unique
    private static volatile String[] spool$blacklistSource;
    @Unique
    private static volatile ObjectOpenHashSet<String> spool$blacklist = new ObjectOpenHashSet<>();

    /**
     * @author BallOfEnergy01
     * @reason Concurrency. Writing (and compressing) the packet is nearly all of the work, so that's done without a
     *         lock.
     */
    @Overwrite
    public static boolean queueSend(EntityPlayerMP player, TileEntity tileEntity, S35PacketUpdateTileEntity packet) {
        if (!SpeedupsConfig.batchDescriptionPacketsCode) return false;

        String[] blacklist = SpeedupsConfig.batchDescriptionBlacklist;
        if (spool$blacklistSource != blacklist) {
            // Replaced instead of changed, so other threads can keep using the old one. The order matters.
            spool$blacklist = new ObjectOpenHashSet<>(blacklist);
            spool$blacklistSource = blacklist;
        }
        if (spool$blacklist.contains(
            tileEntity.getClass()
                .getName()))
            return false;

        PacketBuffer buffer = spool$buffer.get();
        buffer.clear();
        try {
            packet.writePacketData(buffer);
        } catch (IOException e) {
            LOGGER.error(
                "Could not serialize description packet, it will be ignored: {},{},{},{}\n{}",
                packet.func_148856_c(),
                packet.func_148855_d(),
                packet.func_148854_e(),
                packet.func_148853_f(),
                packet.func_148857_g(),
                e);
            return false;
        }

        int length = buffer.writerIndex();
        if (length > MAX_BYTES_PER_PACKET) return false;

        ByteBuf pending = pendingPackets.computeIfAbsent(player, p -> Unpooled.buffer());
        synchronized (pending) {
            if (pending.writerIndex() + length > MAX_BYTES_PER_PACKET) spool$send(player, pending);
            pending.writeInt(length);
            pending.writeBytes(buffer);
        }
        return true;
    }

    /**
     * @author BallOfEnergy01
     * @reason Concurrency.
     */
    @Overwrite
    @SubscribeEvent
    public static void flushMessages(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) pendingPackets.forEach(TileEntityDescriptionBatcherMixin::spool$send);
    }

    @Unique
    private static void spool$send(EntityPlayerMP player, ByteBuf buffer) {
        // noinspection SynchronizationOnLocalVariableOrMethodParameter
        synchronized (buffer) {
            if (!buffer.isReadable()) return; // Another thread was faster.
            // The channel keeps the receiving player in an attribute while sending.
            synchronized (TileEntityDescriptionBatcher.class) {
                send(player, buffer);
            }
        }
    }
}

package com.gamma.spool.compat.appliedenergistics2;

import java.util.Collection;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;

import org.jetbrains.annotations.Nullable;

import com.gamma.spool.util.distancemk2.DistanceUtil;
import com.gamma.spool.util.distancemk2.WorldLinks;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.util.DimensionalCoord;
import appeng.container.AEBaseContainer;
import appeng.hooks.TickHandler;

/**
 * Finds the connections of networks between places which aren't next to each other: quantum bridges, wireless
 * connectors, spatial network relays, and wireless terminals. Everything else is connected by blocks which touch each
 * other, so that's always in one region.
 */
public final class NetworkLinks {

    private NetworkLinks() {}

    public static void init() {
        WorldLinks.setSource(NetworkLinks::collectTerminals);
    }

    /** @return the link, or null if the nodes don't need one */
    @Nullable
    public static WorldLinks.Link create(Object owner, IGridNode a, IGridNode b) {
        DimensionalCoord atA = locate(a);
        DimensionalCoord atB = locate(b);
        if (atA == null || atB == null) return null;
        return WorldLinks
            .create(owner, atA.getDimension(), atA.x >> 4, atA.z >> 4, atB.getDimension(), atB.x >> 4, atB.z >> 4);
    }

    /** An open terminal reads the network while its player is ticking. */
    private static void collectTerminals(Collection<WorldLinks.Link> links) {
        for (EntityPlayerMP player : MinecraftServer.getServer()
            .getConfigurationManager().playerEntityList) {
            if (!(player.openContainer instanceof AEBaseContainer container)
                || !(container.getTarget() instanceof IWirelessTerminal terminal)) continue;
            IGrid grid = terminal.spool$getTargetGrid();
            DimensionalCoord network = grid == null ? null : locate(grid.getPivot());
            if (network == null) continue;
            WorldLinks.Link link = WorldLinks.create(
                player,
                player.dimension,
                DistanceUtil.toChunk(player.posX),
                DistanceUtil.toChunk(player.posZ),
                network.getDimension(),
                network.x >> 4,
                network.z >> 4);
            if (link != null) links.add(link);
        }
    }

    @Nullable
    private static DimensionalCoord locate(@Nullable IGridNode node) {
        return node == null || node.getGridBlock() == null ? null
            : node.getGridBlock()
                .getLocation();
    }

    /**
     * Connecting two networks changes both of them, and the other one could be ticking right now. AE2 calls this at the
     * end of the tick, together with its own work.
     */
    public static void afterTick(Runnable connect) {
        TickHandler.INSTANCE.addCallable(null, world -> {
            connect.run();
            return null;
        });
    }

    /** @return false if the tile entity was removed or unloaded in the meantime, so it must not connect anymore */
    public static boolean isLoaded(TileEntity tile) {
        World world = tile.getWorldObj();
        return !tile.isInvalid() && world != null
            && DimensionManager.getWorld(world.provider.dimensionId) == world
            && world.blockExists(tile.xCoord, tile.yCoord, tile.zCoord)
            && world.getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) == tile;
    }
}

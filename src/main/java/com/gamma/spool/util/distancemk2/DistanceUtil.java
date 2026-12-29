package com.gamma.spool.util.distancemk2;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.DimensionManager;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import com.gamma.spool.config.DistanceThreadingConfig;
import com.gamma.spool.config.ThreadsConfig;

/**
 * Distance threading: each tick phase of a world is split between threads, by region of connected loaded chunks (see
 * {@link RegionMap}). The regions are brought up to date with the loaded chunks and player positions right before each
 * phase, while nothing is ticking.
 */
public class DistanceUtil {

    static final Logger LOGGER = LogManager.getLogger("Spool-DistanceThreading");

    private record Workers(ExecutorService pool, int count) {}

    /** Null while disabled. Shared by all dimensions. */
    private static volatile Workers workers = null;

    public static synchronized void enable() {
        if (workers != null) return;
        int count = ThreadsConfig.getDistanceThreads();
        AtomicInteger index = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(count, runnable -> {
            Thread thread = new Thread(runnable, "Spool-Distance-" + index.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        });
        workers = new Workers(pool, count);
        LOGGER.info("Distance threading system enabled with {} threads", count);
    }

    public static synchronized void disable() {
        Workers old = workers;
        if (old == null) return;
        workers = null;
        old.pool.shutdown();
        LOGGER.info("Distance threading system disabled");
    }

    public static boolean enabled() {
        return workers != null;
    }

    /** @return the batch to tick this world with, or null if the world should be ticked normally. */
    @Nullable
    public static TickBatch begin(World world) {
        if (world.isRemote || !enabled() || !ThreadsConfig.isDistanceThreadingEnabled()) return null;
        TickBatch batch = ((IDistanceWorld) world).spool$getTickBatch();
        if (batch.isRunning()) return null;
        batch.reset();
        return batch;
    }

    /** @return the chunk coordinate of an entity's position. {@code chunkCoordX/Z} is outdated after a teleport. */
    public static int toChunk(double position) {
        return MathHelper.floor_double(position) >> 4;
    }

    /** @return short descriptions of the current state, one per line. */
    public static List<String> describe() {
        Workers current = workers;
        List<String> lines = new ArrayList<>();
        lines.add("Number of distance threads: " + (current == null ? 0 : current.count));
        for (WorldServer world : DimensionManager.getWorlds()) {
            RegionMap regions = ((IDistanceWorld) world).spool$getTickBatch().regions;
            lines.add(
                "Dimension " + world.provider.dimensionId
                    + ": "
                    + regions.chunkCount()
                    + " chunks in "
                    + regions.regionCount()
                    + " regions"
                    + (WorldLinks.groupOf(world.provider.dimensionId) == world.provider.dimensionId ? ""
                        : ", takes turns with dimension " + WorldLinks.groupOf(world.provider.dimensionId)));
        }
        lines.add("Links between regions or dimensions: " + WorldLinks.count());
        return lines;
    }

    /** Asks for more threads. Nothing depends on them, so it's fine if there are none. */
    static void help(Runnable work, int threads) {
        Workers current = workers;
        if (current == null) return;
        try {
            // The calling thread counts as one of them.
            for (int i = Math.min(threads, current.count - 1); i > 0; i--) current.pool.execute(work);
        } catch (RejectedExecutionException ignored) {
            // Being disabled right now.
        }
    }

    /** Must only be called while nothing in this world is ticking. */
    static void updateRegions(World world, RegionMap regions) {
        int count = 0;
        if (world.getChunkProvider() instanceof ILoadedChunkAccessor accessor) {
            List<Chunk> loaded = accessor.spool$getAllLoadedChunks();
            synchronized (loaded) {
                count = loaded.size();
                loaded.toArray(regions.buffer(count));
            }
        }
        int dimension = world.provider.dimensionId;
        regions.update(
            count,
            MinecraftServer.getServer()
                .getTickCounter(),
            WorldLinks.hasLinkedChunks(dimension));
        linkPlayers(world, regions);
        WorldLinks.apply(dimension, regions);
    }

    /** Players in range of each other share a thread, even if the chunks between them aren't loaded. */
    private static void linkPlayers(World world, RegionMap regions) {
        List<EntityPlayer> players = world.playerEntities;
        int count = players.size();
        if (count < 2 || regions.regionCount() < 2) return;

        int limit = getDistanceLimit();
        int[] x = new int[count];
        int[] z = new int[count];
        int seen = 0;
        for (EntityPlayer player : players) {
            if (seen == count) break; // Someone joined just now, they'll be in the next phase.
            x[seen] = toChunk(player.posX);
            z[seen] = toChunk(player.posZ);
            for (int i = 0; i < seen; i++) {
                if (Math.abs(x[seen] - x[i]) <= limit && Math.abs(z[seen] - z[i]) <= limit)
                    regions.link(x[seen], z[seen], x[i], z[i]);
            }
            seen++;
        }
    }

    private static int getDistanceLimit() {
        int viewDistance = MinecraftServer.getServer()
            .getConfigurationManager()
            .getViewDistance() * 2;
        // 0 means automatic. Anything below the view distance can't separate players any sooner.
        return Math.max(viewDistance, DistanceThreadingConfig.threadChunkDistance);
    }
}

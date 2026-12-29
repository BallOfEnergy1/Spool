package com.gamma.spool.util.distancemk2;

import java.util.Arrays;

import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.chunk.Chunk;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

/**
 * Splits the loaded chunks of one world into regions, which can be ticked independently of each other.
 * <p>
 * Threading contract: two loaded chunks within {@link #MERGE_RADIUS} chunks of each other (diagonals included) are
 * always in the same region, and a region is only ever ticked by one thread at a time. So adjacent chunks can never be
 * on different threads.
 * <p>
 * The map is kept up to date by comparing the loaded chunks to those of the last update, so its cost depends on how
 * many
 * chunks changed. Only the thread ticking the world may use it, while nothing in that world is ticking. The exception
 * is
 * {@link #regionOf}, which any thread can use while the regions are being ticked.
 */
final class RegionMap {

    /** 1 is enough for direct neighbors; 2 also keeps an unloaded one-chunk gap from separating two threads. */
    static final int MERGE_RADIUS = 2;

    static final int UNKNOWN = -1;

    /**
     * Unloading a chunk can split a region, which takes a full rebuild to find out. Not splitting it is always safe and
     * only costs some parallelism, so that's done at most this often.
     */
    private static final long SPLIT_INTERVAL_NANOS = 2_000_000_000L;

    private static final Chunk[] NO_CHUNKS = new Chunk[0];

    /** The loaded chunks as of the last update, in the order of the world's list. */
    private Chunk[] chunks = NO_CHUNKS;
    private int chunkCount = 0;
    /** Swapped with {@link #chunks} whenever something changed, so that this doesn't allocate every time. */
    private Chunk[] spare = NO_CHUNKS;

    /** Regions are merged by pointing one to another, use {@link #find} to get the actual one. */
    private final Long2IntOpenHashMap chunkToRegion = new Long2IntOpenHashMap();
    private int[] parent = new int[16];
    private int nextRegion = 0;

    /** Temporary merges between regions which only last until the next update, on top of {@link #parent}. */
    private int[] linkParent = new int[16];
    private boolean linked = false;

    /**
     * Regions of the chunks which were unloaded just now, for {@link #linkChunks}. The blocks of an unloaded chunk are
     * only told about it at the end of the tick, so until then networks still go through it.
     */
    private Long2IntOpenHashMap unloaded = new Long2IntOpenHashMap();
    /** Those of the last tick, in case that they were unloaded after its last phase. */
    private Long2IntOpenHashMap unloadedBefore = new Long2IntOpenHashMap();
    private int lastTick = 0;

    private boolean splitPending = false;
    private long lastRebuild = 0;

    // Read by commands.
    private volatile int regionCount = 0;

    RegionMap() {
        chunkToRegion.defaultReturnValue(UNKNOWN);
        unloaded.defaultReturnValue(UNKNOWN);
        unloadedBefore.defaultReturnValue(UNKNOWN);
    }

    /** @return an array of at least this length to put the loaded chunks in, for {@link #update}. */
    Chunk[] buffer(int count) {
        if (spare.length < count) spare = new Chunk[count + (count >> 2) + 16];
        return spare;
    }

    /**
     * Removes all links and brings the regions up to date with the first chunks in the {@link #buffer}.
     *
     * @param count    number of loaded chunks, their order should be stable
     * @param tick     number of the current tick
     * @param isLinked whether {@link #linkChunks} is going to be used, so unloaded chunks have to be remembered
     */
    void update(int count, int tick, boolean isLinked) {
        linked = false;
        if (tick != lastTick) {
            lastTick = tick;
            Long2IntOpenHashMap old = unloadedBefore;
            unloadedBefore = unloaded;
            unloaded = old;
            if (!old.isEmpty()) {
                old.clear();
                splitPending = true; // They could have kept regions together.
            }
        }

        if (applyChanges(spare, count, isLinked)) {
            Chunk[] old = chunks;
            chunks = spare;
            spare = old;
            // Neither of them may keep an unloaded chunk.
            Arrays.fill(old, null);
            Arrays.fill(chunks, count, chunks.length, null);
            chunkCount = count;
        }

        if (splitPending && (count == 0 || System.nanoTime() - lastRebuild > SPLIT_INTERVAL_NANOS)) rebuild();
    }

    private boolean applyChanges(Chunk[] loaded, int count, boolean isLinked) {
        int common = Math.min(chunkCount, count);
        int now = 0;
        while (now < common && chunks[now] == loaded[now]) now++;
        if (now == count && now == chunkCount) return false;

        // New chunks are at the end of the list, so everything which doesn't match on the way there has been unloaded.
        // For any other order this still ends up correct, it just removes and adds some chunks which didn't change.
        int old = now;
        while (old < chunkCount) {
            if (now < count && chunks[old] == loaded[now]) now++;
            else {
                long chunk = key(chunks[old]);
                int region = chunkToRegion.remove(chunk);
                if (isLinked && region != UNKNOWN) unloaded.put(chunk, region);
                splitPending = true;
            }
            old++;
        }
        while (now < count) add(key(loaded[now++]));
        return true;
    }

    private void rebuild() {
        chunkToRegion.clear();
        nextRegion = 0;
        regionCount = 0;
        for (int i = 0; i < chunkCount; i++) add(key(chunks[i]));
        // The networks in these still hold the chunks around them together.
        long[] gone = unloaded.keySet()
            .toLongArray();
        long[] goneBefore = unloadedBefore.keySet()
            .toLongArray();
        for (long chunk : gone) if (!chunkToRegion.containsKey(chunk)) add(chunk);
        for (long chunk : goneBefore) if (!chunkToRegion.containsKey(chunk)) add(chunk);
        for (long chunk : gone) unloaded.put(chunk, chunkToRegion.get(chunk));
        for (long chunk : goneBefore) unloadedBefore.put(chunk, chunkToRegion.get(chunk));
        // Some of them could be loaded again already, the others must not count as loaded.
        if (gone.length + goneBefore.length > 0) {
            for (long chunk : gone) chunkToRegion.remove(chunk);
            for (long chunk : goneBefore) chunkToRegion.remove(chunk);
            for (int i = 0; i < chunkCount; i++) {
                long chunk = key(chunks[i]);
                if (!chunkToRegion.containsKey(chunk)) {
                    int region = unloaded.get(chunk);
                    chunkToRegion.put(chunk, region == UNKNOWN ? unloadedBefore.get(chunk) : region);
                }
            }
        }
        splitPending = false;
        lastRebuild = System.nanoTime();
    }

    private void add(long chunk) {
        int x = (int) chunk;
        int z = (int) (chunk >> 32);
        int region = UNKNOWN;
        int last = UNKNOWN;
        for (int dx = -MERGE_RADIUS; dx <= MERGE_RADIUS; dx++) {
            for (int dz = -MERGE_RADIUS; dz <= MERGE_RADIUS; dz++) {
                int other = chunkToRegion.get(ChunkCoordIntPair.chunkXZ2Int(x + dx, z + dz));
                if (other == UNKNOWN || other == last) continue; // Mostly the same one again.
                last = other;
                other = find(parent, other);
                if (region == UNKNOWN) region = other;
                else if (region != other) {
                    int merged = Math.min(region, other);
                    parent[Math.max(region, other)] = merged;
                    region = merged;
                    regionCount--;
                }
            }
        }
        if (region == UNKNOWN) {
            region = nextRegion++;
            if (region == parent.length) parent = Arrays.copyOf(parent, region * 2);
            parent[region] = region;
            regionCount++;
        }
        chunkToRegion.put(chunk, region);
    }

    /** Makes two chunks share a region until the next update, even if they aren't connected. */
    void link(int x1, int z1, int x2, int z2) {
        link(regionOf(x1, z1), regionOf(x2, z2));
    }

    /** Like {@link #link}, but also works with chunks which were unloaded just now. */
    void linkChunks(long chunk1, long chunk2) {
        link(regionForLink(chunk1), regionForLink(chunk2));
    }

    private int regionForLink(long chunk) {
        int region = chunkToRegion.get(chunk);
        if (region == UNKNOWN) region = unloaded.get(chunk);
        if (region == UNKNOWN) region = unloadedBefore.get(chunk);
        return region == UNKNOWN ? UNKNOWN : root(region);
    }

    private void link(int a, int b) {
        if (a == b || a == UNKNOWN || b == UNKNOWN) return;
        if (!linked) {
            if (linkParent.length < nextRegion) linkParent = new int[parent.length];
            for (int i = 0; i < nextRegion; i++) linkParent[i] = i;
            linked = true;
        }
        linkParent[Math.max(a, b)] = Math.min(a, b);
    }

    /** @return the region of this chunk, or {@link #UNKNOWN} if it isn't loaded. Always below {@link #regionLimit}. */
    int regionOf(int chunkX, int chunkZ) {
        int region = chunkToRegion.get(key(chunkX, chunkZ));
        return region == UNKNOWN ? UNKNOWN : root(region);
    }

    private int root(int region) {
        region = find(parent, region);
        return linked ? find(linkParent, region) : region;
    }

    int regionLimit() {
        return nextRegion;
    }

    int regionCount() {
        return regionCount;
    }

    int chunkCount() {
        return chunkCount;
    }

    static long key(int chunkX, int chunkZ) {
        return ChunkCoordIntPair.chunkXZ2Int(chunkX, chunkZ);
    }

    private static long key(Chunk chunk) {
        return key(chunk.xPosition, chunk.zPosition);
    }

    private static int find(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }
}

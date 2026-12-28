package com.gamma.spool.util.path;

import java.util.Arrays;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.pathfinding.PathEntity;
import net.minecraft.pathfinding.PathFinder;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.chunk.IChunkProvider;

/**
 * The last path which a mob has asked for. Mobs often ask for the same one again: archers do so every tick, and others
 * keep trying to reach something that they can't.
 * <p>
 * A path only depends on the position of the mob and its target (in whole blocks), the size and the settings of the
 * mob, and the blocks which were looked at. If all of these are the same, then so is the path. That's also why it can
 * be searched ahead of time, by another thread: if anything did change until the mob asks for it, then it's searched
 * again.
 */
public final class MobPath {

    private final EntityLiving mob;

    // The last request.
    private Entity target;
    private float range;
    private boolean enterDoors, breakDoors, avoidWater, canSwim;
    private int requestedAt = -1;
    private boolean requestedTwice;

    // The last search.
    private final int[] key = new int[KEY_LENGTH];
    private boolean known = false;
    private PathPoint[] points;
    private int searchedAt;
    /** Three for every chunk which was looked at: the position (x, z) and its stamp. */
    private long[] chunks = new long[12];
    private int chunkCount;
    private boolean nearLava, inLava;
    /** How long it took in nanoseconds. */
    private long cost;

    private static final int KEY_LENGTH = 16;

    /** In nanoseconds. */
    private static final long EXPENSIVE = 50_000;

    public MobPath(EntityLiving mob) {
        this.mob = mob;
    }

    /** The same as {@link World#getPathEntityToEntity}. */
    public PathEntity request(World world, Entity target, float range, boolean enterDoors, boolean breakDoors,
        boolean avoidWater, boolean canSwim) {
        setRequest(target, range, enterDoors, breakDoors, avoidWater, canSwim);
        if (requestedAt != mob.ticksExisted) requestedTwice = requestedAt == mob.ticksExisted - 1;
        requestedAt = mob.ticksExisted;
        if (isKnown(world)) return points == null ? null : new PathEntity(points);

        known = false;
        PathSearch search = PathSearch.get();
        search.forgetLast();
        long start = System.nanoTime();
        PathEntity path = world.getPathEntityToEntity(mob, target, range, enterDoors, breakDoors, avoidWater, canSwim);
        remember(search, System.nanoTime() - start);
        return path;
    }

    /** @return whether it asked for this in both of its last two ticks, as archers do. It's likely to do it again. */
    public boolean isRequestedEveryTick() {
        return requestedTwice && requestedAt == mob.ticksExisted && target != null && !target.isDead;
    }

    /**
     * Most searches only take a few microseconds. It takes much longer to do one of these in another thread, so only
     * the others are worth it. Those are mostly from mobs which can't reach their target.
     */
    public boolean isExpensive() {
        return cost >= EXPENSIVE;
    }

    public void setRequest(Entity target, float range, boolean enterDoors, boolean breakDoors, boolean avoidWater,
        boolean canSwim) {
        this.target = target;
        this.range = range;
        this.enterDoors = enterDoors;
        this.breakDoors = breakDoors;
        this.avoidWater = avoidWater;
        this.canSwim = canSwim;
    }

    /** @return how long searching for it will probably take in nanoseconds */
    long getCost() {
        return cost;
    }

    /**
     * Searches for it. This can be done by any thread, but nothing in this part of the world can be ticking.
     */
    void searchAhead(World world) {
        known = false;
        // The result couldn't be used in these cases.
        if (canSwim && mob.isInWater() || !areChunksLoaded(world)) return;
        PathSearch search = PathSearch.get();
        search.forgetLast();
        search.setAhead(true);
        long start = System.nanoTime();
        try {
            new PathFinder(world, enterDoors, breakDoors, avoidWater, canSwim).createEntityPathTo(mob, target, range);
        } catch (PathSearch.NeedsOwnThread e) {
            return;
        } finally {
            search.setAhead(false);
        }
        remember(search, System.nanoTime() - start);
    }

    private void remember(PathSearch search, long time) {
        cost = time;
        if (!search.hasReusableLast() || !writeKey(null)) return;
        points = search.getLast();
        nearLava = search.isNearLava();
        inLava = nearLava && mob.handleLavaMovement();
        long[] looked = search.getChunks();
        chunkCount = search.getChunkCount();
        if (chunks.length < chunkCount * 3) chunks = new long[chunkCount * 3];
        System.arraycopy(looked, 0, chunks, 0, chunkCount * 3);
        searchedAt = mob.ticksExisted;
        known = true;
    }

    /** @return whether the last search would have the same result if it was done again for the last request */
    public boolean isKnown(World world) {
        if (!known || mob.ticksExisted - searchedAt >= BlockChecks.MAX_AGE || !writeKey(key)) return false;
        if (nearLava && mob.handleLavaMovement() != inLava) return false;

        IChunkProvider provider = world.getChunkProvider();
        for (int i = 0; i < chunkCount * 3; i += 3) {
            int x = (int) chunks[i];
            int z = (int) chunks[i + 1];
            if (!provider.chunkExists(x, z)
                || ((IBlockStamp) provider.provideChunk(x, z)).spool$getBlockStamp() != chunks[i + 2]) return false;
        }
        return areChunksLoaded(world);
    }

    /** Vanilla loads all chunks around the mob for each search, so nothing can be skipped if that's needed. */
    private boolean areChunksLoaded(World world) {
        IChunkProvider provider = world.getChunkProvider();
        int x = MathHelper.floor_double(mob.posX);
        int z = MathHelper.floor_double(mob.posZ);
        int distance = (int) (range + 16);
        for (int cx = x - distance >> 4; cx <= x + distance >> 4; cx++)
            for (int cz = z - distance >> 4; cz <= z + distance >> 4; cz++)
                if (!provider.chunkExists(cx, cz)) return false;
        return true;
    }

    /**
     * Everything that decides which path is found, except for the blocks.
     *
     * @param compare if not null, only compares with this
     * @return false if it's different, or if it can't be reused at all
     */
    private boolean writeKey(int[] compare) {
        // Swimming mobs start at the surface, wherever that is.
        if (canSwim && mob.isInWater()) return false;
        int[] key = compare == null ? this.key : KEYS.get();
        key[0] = MathHelper.floor_double(mob.boundingBox.minX);
        key[1] = MathHelper.floor_double(mob.boundingBox.minY + 0.5);
        key[2] = MathHelper.floor_double(mob.boundingBox.minZ);
        key[3] = MathHelper.floor_double(target.posX - (double) (mob.width / 2));
        key[4] = MathHelper.floor_double(target.boundingBox.minY);
        key[5] = MathHelper.floor_double(target.posZ - (double) (mob.width / 2));
        key[6] = MathHelper.floor_float(mob.width + 1);
        key[7] = MathHelper.floor_float(mob.height + 1);
        // Mobs on rails can walk on other rails.
        key[8] = MathHelper.floor_double(mob.posX);
        key[9] = MathHelper.floor_double(mob.posY);
        key[10] = MathHelper.floor_double(mob.posZ);
        key[11] = mob.getMaxSafePointTries();
        key[12] = Float.floatToIntBits(range);
        key[13] = (enterDoors ? 1 : 0) | (breakDoors ? 2 : 0) | (avoidWater ? 4 : 0) | (canSwim ? 8 : 0);
        return compare == null || Arrays.equals(key, compare);
    }

    private static final ThreadLocal<int[]> KEYS = ThreadLocal.withInitial(() -> new int[KEY_LENGTH]);
}

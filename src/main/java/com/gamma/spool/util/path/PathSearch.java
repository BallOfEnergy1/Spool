package com.gamma.spool.util.path;

import java.util.Arrays;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.pathfinding.PathEntity;
import net.minecraft.pathfinding.PathFinder;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

/**
 * Finds exactly the same paths as {@link PathFinder}, as it does the same steps in the same order. It's only faster
 * because it remembers what it has already checked: vanilla checks if the mob fits into the same position again from
 * every position next to it. Nothing can change while it's searching.
 * <p>
 * Whether a mob can be in a block is still decided by {@link PathFinder#func_82565_a}, so changes which other mods make
 * to it keep working.
 * <p>
 * Every thread has one of these, which it reuses for all of its searches.
 */
public final class PathSearch {

    private static final ThreadLocal<PathSearch> current = ThreadLocal.withInitial(PathSearch::new);

    public static PathSearch get() {
        return current.get();
    }

    // Every position which was looked at has a record of 16 ints (one cache line).
    private static final int RECORD_SHIFT = 4;
    private static final int X = 0, Y = 1, Z = 2;
    /** Result for the block at this position. */
    private static final int BLOCK = 3;
    /** Result for a mob which is at this position. */
    private static final int MOB = 4;
    /** Where a mob ends up when walking here; the second one is if it could jump. */
    private static final int SAFE = 5, SAFE_JUMP = 6;
    /** Record of the position it came from. */
    private static final int PREVIOUS = 7;
    /** Position in the heap, or one of the two below. */
    private static final int STATE = 8;
    /** Distances, these are floats. */
    private static final int TOTAL = 9, TO_END = 10;
    /** Records of the positions above and below. */
    private static final int ABOVE = 11, BELOW = 12;

    private static final int NONE = -1;
    /** Not calculated yet. */
    private static final int UNKNOWN = -100;

    private static final int NEW = -1, DONE = -2;

    /** Only very rare searches need more than this, 4 MB. */
    private static final int MAX_KEPT = 1 << 20;

    private int[] records = new int[256 << RECORD_SHIFT];
    private int recordCount;

    /** Hash table: the number of the search in the upper half, so it never has to be cleared, and the record. */
    private long[] table = new long[1024];
    private int search;

    private int[] heap = new int[256];
    private float[] heapDistances = new float[256];
    private int heapSize;

    private static final int CHUNKS = 8;
    private final Chunk[] chunks = new Chunk[CHUNKS * CHUNKS];
    /** The checks of the chunk at the same index above. */
    private final BlockChecks[] checks = new BlockChecks[CHUNKS * CHUNKS];
    /** Kept between searches, as there are often many mobs in the same place. */
    private final BlockChecks[] knownChecks = new BlockChecks[256];
    private final SingleBlock singleBlock = new SingleBlock(this);

    // The current search.
    private Entity entity;
    private boolean avoidWater, breakDoors, enterDoors;
    private int settings;
    private int width, height, depth, maxFall;
    /** Whether it's only this mob, or only this thread, for which the last block has this result. */
    private boolean special;

    // About the last search.
    private boolean ahead;
    private boolean reusable;
    private boolean nearLava;
    private PathPoint[] last;
    private long[] lookedAt = new long[3 * 16];
    private int lookedAtCount;

    private PathSearch() {}

    /** The path can only be searched by the thread which is ticking the mob. */
    static final class NeedsOwnThread extends RuntimeException {

        private static final NeedsOwnThread INSTANCE = new NeedsOwnThread();

        private NeedsOwnThread() {
            super(null, null, false, false);
        }
    }

    /** Vanilla's check is asked about a single block at a time. This also gives it a faster way to get that block. */
    public static final class SingleBlock extends PathPoint {

        private final PathSearch search;

        private SingleBlock(PathSearch search) {
            super(1, 1, 1);
            this.search = search;
        }

        /** Like {@link World#getBlock}. */
        public Block getBlock(World world, int x, int y, int z) {
            return search.getBlock(world, x, y, z);
        }
    }

    /**
     * @param size the size of the entity in blocks
     * @return the path, or null if there is none
     */
    public PathEntity find(Entity entity, PathPoint start, PathPoint end, PathPoint size, float maxDistance,
        boolean avoidWater, boolean breakDoors, boolean enterDoors) {
        this.entity = entity;
        this.avoidWater = avoidWater;
        this.breakDoors = breakDoors;
        this.enterDoors = enterDoors;
        settings = (avoidWater ? 1 : 0) | (breakDoors ? 2 : 0) | (enterDoors ? 4 : 0);
        reusable = false;
        nearLava = false;
        lookedAtCount = 0;
        last = null;
        width = size.xCoord;
        height = size.yCoord;
        depth = size.zCoord;
        maxFall = entity.getMaxSafePointTries();
        recordCount = 0;
        heapSize = 0;
        if (++search < 0) {
            Arrays.fill(table, 0);
            search = 1;
        }
        try {
            reusable = true; // Until something is found which isn't.
            last = find(start, end, maxDistance);
            return last == null ? null : new PathEntity(last);
        } catch (Throwable t) {
            reusable = false;
            throw t;
        } finally {
            // Don't keep any of these in memory.
            this.entity = null;
            Arrays.fill(chunks, null);
            if (records.length > MAX_KEPT) {
                records = new int[256 << RECORD_SHIFT];
                table = new long[1024];
            }
        }
    }

    /** Makes sure that nothing from an earlier search can be mistaken for the last one. */
    void forgetLast() {
        reusable = false;
        last = null;
    }

    /** @return whether the last search has the same result again if nothing around it has changed */
    boolean hasReusableLast() {
        return reusable;
    }

    /** @return the path which was found by the last search, or null if there was none */
    PathPoint[] getLast() {
        return last;
    }

    boolean isNearLava() {
        return nearLava;
    }

    /** @return for every chunk which was looked at: the position (x, z) and its stamp */
    long[] getChunks() {
        return lookedAt;
    }

    int getChunkCount() {
        return lookedAtCount;
    }

    /** @param ahead whether this isn't the thread which ticks the mob, so it can't do anything but look */
    void setAhead(boolean ahead) {
        this.ahead = ahead;
    }

    private PathPoint[] find(PathPoint startPoint, PathPoint end, float maxDistance) {
        int endX = end.xCoord, endY = end.yCoord, endZ = end.zCoord;
        int start = record(startPoint.xCoord, startPoint.yCoord, startPoint.zCoord);
        float closestDistance = distance(start, endX, endY, endZ);
        int closest = start;
        records[start + TOTAL] = 0; // The bits of 0f.
        push(start, closestDistance);

        while (heapSize > 0) {
            int point = pop();
            int[] r = records;
            int x = r[point + X], y = r[point + Y], z = r[point + Z];
            if (x == endX && y == endY && z == endZ) return createPath(point);

            float distance = distance(point, endX, endY, endZ);
            if (distance < closestDistance) {
                closestDistance = distance;
                closest = point;
            }

            r[point + STATE] = DONE;
            float total = Float.intBitsToFloat(r[point + TOTAL]);
            boolean jump = checkMob(above(point)) == 1;

            // All of them have to be known before the first is added, the same as in vanilla.
            int a = safePoint(x, y, z + 1, jump);
            int b = safePoint(x - 1, y, z, jump);
            int c = safePoint(x + 1, y, z, jump);
            int d = safePoint(x, y, z - 1, jump);
            if (a != NONE) visit(point, a, total, x, y, z, endX, endY, endZ, maxDistance);
            if (b != NONE) visit(point, b, total, x, y, z, endX, endY, endZ, maxDistance);
            if (c != NONE) visit(point, c, total, x, y, z, endX, endY, endZ, maxDistance);
            if (d != NONE) visit(point, d, total, x, y, z, endX, endY, endZ, maxDistance);
        }
        return closest == start ? null : createPath(closest);
    }

    private void visit(int from, int point, float total, int x, int y, int z, int endX, int endY, int endZ,
        float maxDistance) {
        int[] r = records;
        int state = r[point + STATE];
        if (state == DONE) return;
        float toEnd;
        if (state == NEW) {
            toEnd = distance(point, endX, endY, endZ);
            if (!((float) Math.sqrt(toEnd) < maxDistance)) return;
            r[point + TO_END] = Float.floatToRawIntBits(toEnd);
        } else toEnd = Float.intBitsToFloat(r[point + TO_END]);

        total += distance(point, x, y, z);
        if (state != NEW && !(total < Float.intBitsToFloat(r[point + TOTAL]))) return;
        r[point + PREVIOUS] = from;
        r[point + TOTAL] = Float.floatToRawIntBits(total);
        if (state == NEW) push(point, total + toEnd);
        else {
            float distance = total + toEnd;
            if (distance < heapDistances[state]) siftUp(state, point, distance);
            else siftDown(state, point, distance);
        }
    }

    private float distance(int record, int x, int y, int z) {
        int[] r = records;
        float dx = (float) (x - r[record + X]);
        float dy = (float) (y - r[record + Y]);
        float dz = (float) (z - r[record + Z]);
        return dx * dx + dy * dy + dz * dz;
    }

    private PathPoint[] createPath(int last) {
        int[] r = records;
        int length = 0;
        for (int i = last; i != NONE; i = r[i + PREVIOUS]) length++;
        PathPoint[] points = new PathPoint[length];
        for (int i = last; i != NONE; i = r[i + PREVIOUS])
            points[--length] = new PathPoint(r[i + X], r[i + Y], r[i + Z]);
        return points;
    }

    // What vanilla does in getSafePoint.
    private int safePoint(int x, int y, int z, boolean jump) {
        int target = record(x, y, z);
        int field = target + (jump ? SAFE_JUMP : SAFE);
        int known = records[field];
        if (known != UNKNOWN) return known;
        int safe = findSafePoint(target, jump);
        records[field] = safe;
        return safe;
    }

    private int findSafePoint(int target, boolean jump) {
        int result = checkMob(target);
        if (result == 2) return target;
        if (result != 1) {
            if (!jump || result == -3 || result == -4) return NONE;
            target = above(target);
            if (checkMob(target) != 1) return NONE;
        }

        int point = target;
        int y = records[target + Y];
        int fallen = 0;
        int ground = 0;
        while (y > 0) {
            int below = below(target);
            ground = checkMob(below);
            if (avoidWater && ground == -1) return NONE;
            if (ground != 1) break;
            if (fallen++ >= maxFall) return NONE;
            target = below;
            if (--y > 0) point = target;
        }
        return ground == -2 ? NONE : point;
    }

    /** @return what vanilla's getVerticalOffset would for the whole mob */
    private int checkMob(int position) {
        int known = records[position + MOB];
        if (known != UNKNOWN) return known;

        int result = 1;
        if (width == 1 && depth == 1) {
            int block = position;
            for (int i = 0; i < height; i++) {
                if (i > 0) block = above(block);
                int single = checkBlock(block);
                if (single <= 0) {
                    result = single;
                    break;
                }
                if (single == 2) result = 2;
            }
        } else {
            int x = records[position + X], y = records[position + Y], z = records[position + Z];
            loop: for (int i = 0; i < width; i++) for (int j = 0; j < height; j++) for (int k = 0; k < depth; k++) {
                int single = checkBlock(record(x + i, y + j, z + k));
                if (single <= 0) {
                    result = single;
                    break loop;
                }
                if (single == 2) result = 2;
            }
        }
        records[position + MOB] = result;
        return result;
    }

    private int checkBlock(int position) {
        int[] r = records;
        int result = r[position + BLOCK];
        if (result != UNKNOWN) return result;

        int x = r[position + X], y = r[position + Y], z = r[position + Z];
        BlockChecks checks = null;
        if (y >= 0 && y < 256) {
            if (getChunk(entity.worldObj, x >> 4, z >> 4) != null) {
                checks = this.checks[chunkIndex(x >> 4, z >> 4)];
                result = checks.get(x, y, z);
                if (result != BlockChecks.UNKNOWN) {
                    r[position + BLOCK] = result;
                    return result;
                }
            }
        }

        special = false;
        result = PathFinder.func_82565_a(entity, x, y, z, singleBlock, avoidWater, breakDoors, enterDoors);
        if (checks != null && !special) checks.set(x, y, z, result);
        records[position + BLOCK] = result;
        return result;
    }

    private static int chunkIndex(int x, int z) {
        return (x & CHUNKS - 1) * CHUNKS + (z & CHUNKS - 1);
    }

    private Block getBlock(World world, int x, int y, int z) {
        if (y < 0 || y >= 256) return Blocks.air;
        Chunk chunk = getChunk(world, x >> 4, z >> 4);
        if (chunk == null) return Blocks.air;
        Block block = chunk.getBlock(x & 15, y, z & 15);
        if (block == Blocks.air) return block;

        if (block.getMaterial() == Material.lava) {
            nearLava = true;
            special = true; // Mobs in lava can walk through it.
        } else if (block.getRenderType() == 9) special = true; // Mobs on rails can walk on them.
        if (!BlockChecks.isVanilla(block)) {
            if (ahead) throw NeedsOwnThread.INSTANCE;
            special = true;
            reusable = false;
        }
        return block;
    }

    /** @return null outside of the world */
    private Chunk getChunk(World world, int x, int z) {
        int index = chunkIndex(x, z);
        Chunk chunk = chunks[index];
        if (chunk != null && chunk.xPosition == x && chunk.zPosition == z) return chunk;
        if (x < -1875000 || z < -1875000 || x >= 1875000 || z >= 1875000) return null;

        if (ahead && !world.getChunkProvider()
            .chunkExists(x, z)) throw NeedsOwnThread.INSTANCE;
        chunk = world.getChunkFromChunkCoords(x, z);
        long stamp = ((IBlockStamp) chunk).spool$getBlockStamp();

        if (lookedAt.length < (lookedAtCount + 1) * 3) lookedAt = Arrays.copyOf(lookedAt, lookedAt.length * 2);
        lookedAt[lookedAtCount * 3] = x;
        lookedAt[lookedAtCount * 3 + 1] = z;
        lookedAt[lookedAtCount * 3 + 2] = stamp;
        lookedAtCount++;

        checks[index] = getChecks(x, z, stamp, world.getTotalWorldTime());
        chunks[index] = chunk;
        return chunk;
    }

    private BlockChecks getChecks(int x, int z, long stamp, long time) {
        Class<?> kind = entity.getClass();
        int hash = (x * 31 + z) * 0x9E3779B9 + settings * 0x5F356495 + kind.hashCode();
        hash ^= hash >>> 16;

        int free = NONE;
        for (int i = 0; i < 4; i++) {
            int slot = hash + i & knownChecks.length - 1;
            BlockChecks known = knownChecks[slot];
            if (known == null) {
                known = knownChecks[slot] = new BlockChecks();
                known.reset(stamp, kind, settings, time);
            }
            if (known.isFor(stamp, kind, settings, time)) {
                known.usedBy = search;
                return known;
            }
            // Replace the one which wasn't used for the longest time, but never one of this search.
            if (known.usedBy != search && (free == NONE || known.usedBy < knownChecks[free].usedBy)) free = slot;
        }

        BlockChecks checks;
        if (free != NONE) checks = knownChecks[free];
        else checks = knownChecks[hash & knownChecks.length - 1] = new BlockChecks();
        checks.reset(stamp, kind, settings, time);
        checks.usedBy = search;
        return checks;
    }

    // Records.

    private int above(int record) {
        int above = records[record + ABOVE];
        if (above != NONE) return above;
        above = record(records[record + X], records[record + Y] + 1, records[record + Z]);
        records[record + ABOVE] = above;
        records[above + BELOW] = record;
        return above;
    }

    private int below(int record) {
        int below = records[record + BELOW];
        if (below != NONE) return below;
        below = record(records[record + X], records[record + Y] - 1, records[record + Z]);
        records[record + BELOW] = below;
        records[below + ABOVE] = record;
        return below;
    }

    /** @return the record of this position, which is created if there is none. */
    private int record(int x, int y, int z) {
        int[] r = records;
        int mask = table.length - 1;
        int i = hash(x, y, z) & mask;
        long entry;
        while ((entry = table[i]) >>> 32 == search) {
            int record = (int) entry;
            if (r[record + X] == x && r[record + Z] == z && r[record + Y] == y) return record;
            i = i + 1 & mask;
        }

        int record = recordCount << RECORD_SHIFT;
        if (record == r.length) records = r = Arrays.copyOf(r, r.length * 2);
        r[record + X] = x;
        r[record + Y] = y;
        r[record + Z] = z;
        table[i] = (long) search << 32 | record;
        if (++recordCount > table.length >> 1) growTable();
        r[record + BLOCK] = UNKNOWN;
        r[record + MOB] = UNKNOWN;
        r[record + SAFE] = UNKNOWN;
        r[record + SAFE_JUMP] = UNKNOWN;
        r[record + PREVIOUS] = NONE;
        r[record + STATE] = NEW;
        r[record + ABOVE] = NONE;
        r[record + BELOW] = NONE;
        return record;
    }

    private static int hash(int x, int y, int z) {
        int hash = x * 0x9E3779B9 + z * 0x5F356495 + y * 0x2545F491;
        return hash ^ hash >>> 15;
    }

    private void growTable() {
        long[] grown = new long[table.length * 2];
        int mask = grown.length - 1;
        for (int n = 0; n < recordCount; n++) {
            int record = n << RECORD_SHIFT;
            int i = hash(records[record + X], records[record + Y], records[record + Z]) & mask;
            while (grown[i] != 0) i = i + 1 & mask;
            grown[i] = (long) search << 32 | record;
        }
        table = grown;
    }

    // The same heap as vanilla's Path, which decides which one of several equally good positions is next.

    private void push(int record, float distance) {
        if (heapSize == heap.length) {
            heap = Arrays.copyOf(heap, heapSize * 2);
            heapDistances = Arrays.copyOf(heapDistances, heapSize * 2);
        }
        siftUp(heapSize++, record, distance);
    }

    private int pop() {
        int first = heap[0];
        int size = --heapSize;
        if (size > 0) siftDown(0, heap[size], heapDistances[size]);
        return first;
    }

    private void siftUp(int index, int record, float distance) {
        int[] heap = this.heap;
        float[] distances = heapDistances;
        while (index > 0) {
            int parent = index - 1 >> 1;
            if (distance >= distances[parent]) break;
            move(heap[parent], distances[parent], index);
            index = parent;
        }
        move(record, distance, index);
    }

    private void siftDown(int index, int record, float distance) {
        int[] heap = this.heap;
        float[] distances = heapDistances;
        int size = heapSize;
        while (true) {
            int left = 1 + (index << 1);
            if (left >= size) break;
            int right = left + 1;
            float leftDistance = distances[left];
            float rightDistance = right >= size ? Float.POSITIVE_INFINITY : distances[right];
            if (leftDistance < rightDistance) {
                if (leftDistance >= distance) break;
                move(heap[left], leftDistance, index);
                index = left;
            } else {
                if (rightDistance >= distance) break;
                move(heap[right], rightDistance, index);
                index = right;
            }
        }
        move(record, distance, index);
    }

    private void move(int record, float distance, int index) {
        heap[index] = record;
        heapDistances[index] = distance;
        records[record + STATE] = index;
    }
}

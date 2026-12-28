package com.gamma.spool.util.randomtick;

import net.minecraft.block.Block;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/**
 * A chunk which is going to be ticked, and which of its blocks are picked for a random tick. Vanilla picks three blocks
 * in every section with crops, leaves and so on, but nearly all of them turn out not to need one.
 * <p>
 * The positions only depend on {@link #seed}. So {@link #lookAhead} can find out which blocks need a tick ahead of
 * time, in any thread, and it doesn't matter for the result whether it did.
 */
public final class ChunkTick {

    private static final int PICKS_PER_SECTION = 3;

    /** More sections than this don't fit into {@link #picked}. Vanilla has 16. */
    private static final int MAX_SECTIONS = Long.SIZE / PICKS_PER_SECTION;

    private static final int PICKS_OF_SECTION = (1 << PICKS_PER_SECTION) - 1;

    private int x, z;
    private int seed;

    /** The chunk which was looked at ahead of time, or null. */
    private Chunk known;
    /** One bit for each pick, set if that block needs a tick. Only valid for {@link #known}. */
    private long picked;

    void set(int x, int z, int worldSeed) {
        this.x = x;
        this.z = z;
        seed = scramble(worldSeed + x * 0x1F1F1F1F ^ z * 0x5F356495);
        known = null;
    }

    public int getX() {
        return x;
    }

    public int getZ() {
        return z;
    }

    /** @return a random number for this tick of this chunk, for anything but the random block ticks */
    public int getSeed() {
        return seed;
    }

    /** Finds the blocks which need a tick. Any thread can do this, but nothing in this chunk can be ticking. */
    void lookAhead(World world) {
        IChunkProvider provider = world.getChunkProvider();
        if (!provider.chunkExists(x, z)) return;
        Chunk chunk = provider.provideChunk(x, z);
        ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
        if (sections.length > MAX_SECTIONS) return;

        long found = 0;
        int random = firstPick();
        for (int i = 0; i < sections.length; i++) {
            ExtendedBlockStorage section = sections[i];
            boolean needed = section != null && section.getNeedsRandomTick();
            for (int j = 0; j < PICKS_PER_SECTION; j++) {
                random = next(random);
                if (needed && getBlock(section, random >> 2).getTickRandomly())
                    found |= 1L << i * PICKS_PER_SECTION + j;
            }
        }
        picked = found;
        known = chunk;
    }

    /** Ticks the picked blocks. */
    public void tickBlocks(World world, Chunk chunk) {
        BlockChanges changes = BlockChanges.get();
        boolean isKnown = known == chunk && !changes.affect(chunk);
        known = null; // This object is kept, the chunk shouldn't be.
        if (isKnown && picked == 0) return;

        int random = firstPick();
        ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
        for (int i = 0; i < sections.length; i++) {
            ExtendedBlockStorage section = sections[i];
            int picks = isKnown ? (int) (picked >>> i * PICKS_PER_SECTION) & PICKS_OF_SECTION
                : section != null && section.getNeedsRandomTick() ? PICKS_OF_SECTION : 0;

            for (int j = 0; j < PICKS_PER_SECTION; j++) {
                random = next(random);
                if ((picks & 1 << j) == 0) continue;
                int position = random >> 2;
                // Always the block which is there now, no matter what was found ahead of time.
                Block block = getBlock(section, position);
                if (!block.getTickRandomly()) continue;

                block.updateTick(
                    world,
                    (x << 4) + (position & 15),
                    section.getYLocation() + (position >> 16 & 15),
                    (z << 4) + (position >> 8 & 15),
                    world.rand);
                if (isKnown && changes.affect(chunk)) {
                    // That could have been one of the next blocks, so look at all of them from here on.
                    isKnown = false;
                    picks = PICKS_OF_SECTION;
                }
            }
        }
    }

    private static Block getBlock(ExtendedBlockStorage section, int position) {
        return section.getBlockByExtId(position & 15, position >> 16 & 15, position >> 8 & 15);
    }

    private int firstPick() {
        return scramble(~seed);
    }

    /** Vanilla's own random numbers for this, see {@link World#updateLCG}. */
    public static int next(int random) {
        return random * 3 + 1013904223;
    }

    /** Every bit of the result depends on all others, or neighboring chunks would pick the same positions. */
    private static int scramble(int number) {
        number = (number ^ number >>> 16) * 0x85EBCA6B;
        number = (number ^ number >>> 13) * 0xC2B2AE35;
        return number ^ number >>> 16;
    }
}

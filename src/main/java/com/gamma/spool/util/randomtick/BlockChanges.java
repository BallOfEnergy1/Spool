package com.gamma.spool.util.randomtick;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/**
 * The chunk sections in which a thread changed blocks since it started ticking chunks. Only few do in a tick, so it's
 * much faster to compare against those than to look at every section again.
 */
public final class BlockChanges {

    /** When there are more changed sections than this, it's no longer worth it to tell them apart. */
    private static final int LIMIT = 32;

    /** How many threads are recording, so that all others (generating a chunk sets thousands of blocks) can skip it. */
    private static final AtomicInteger recording = new AtomicInteger();

    private static final ThreadLocal<BlockChanges> current = ThreadLocal.withInitial(BlockChanges::new);

    private final ExtendedBlockStorage[] sections = new ExtendedBlockStorage[LIMIT];
    private int count = 0;
    private boolean active = false;

    private BlockChanges() {}

    /** @return the one of this thread */
    static BlockChanges get() {
        return current.get();
    }

    /** Must be called after every change of blocks. */
    public static void record(ExtendedBlockStorage section) {
        if (recording.get() == 0) return;
        BlockChanges changes = current.get();
        if (changes.active) changes.add(section);
    }

    private void add(ExtendedBlockStorage section) {
        if (count > LIMIT) return;
        for (int i = 0; i < count; i++) if (sections[i] == section) return;
        if (count < LIMIT) sections[count] = section;
        count++;
    }

    void start() {
        if (active) return;
        active = true;
        recording.incrementAndGet();
    }

    void stop() {
        if (!active) return;
        active = false;
        recording.decrementAndGet();
        Arrays.fill(sections, null);
        count = 0;
    }

    /** @return whether blocks could have changed in this chunk since {@link #start} */
    boolean affect(Chunk chunk) {
        if (!active || count > LIMIT) return true;
        if (count == 0) return false;
        for (ExtendedBlockStorage section : chunk.getBlockStorageArray()) {
            if (section == null) continue;
            for (int i = 0; i < count; i++) if (sections[i] == section) return true;
        }
        return false;
    }
}

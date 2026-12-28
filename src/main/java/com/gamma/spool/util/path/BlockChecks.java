package com.gamma.spool.util.path;

import java.util.Arrays;

import net.minecraft.block.Block;
import net.minecraft.world.IBlockAccess;

/**
 * Whether mobs can be in the blocks of a chunk, for one kind of mob. This is only valid as long as none of the blocks
 * change.
 */
final class BlockChecks {

    /** The result isn't known. */
    static final byte UNKNOWN = Byte.MIN_VALUE;

    private final byte[][] sections = new byte[16][];
    private long stamp = -1;
    private Class<?> kind;
    private int settings;
    private long since;

    /** In ticks, in case that a mod changes blocks in a way that isn't noticed. */
    static final int MAX_AGE = 20;

    /** The last search which used this. While it's searching, this can't be used for another chunk. */
    int usedBy;

    boolean isFor(long stamp, Class<?> kind, int settings, long time) {
        return this.stamp == stamp && this.kind == kind
            && this.settings == settings
            && time >= since
            && time - since < MAX_AGE;
    }

    /** Forgets everything, and makes this the results of the given chunk and kind of mob. */
    void reset(long stamp, Class<?> kind, int settings, long time) {
        this.stamp = stamp;
        this.kind = kind;
        this.settings = settings;
        since = time;
        for (byte[] section : sections) if (section != null) Arrays.fill(section, UNKNOWN);
    }

    byte get(int x, int y, int z) {
        byte[] section = sections[y >> 4];
        return section == null ? UNKNOWN : section[(y & 15) << 8 | (z & 15) << 4 | x & 15];
    }

    void set(int x, int y, int z, int result) {
        byte[] section = sections[y >> 4];
        if (section == null) {
            section = sections[y >> 4] = new byte[4096];
            Arrays.fill(section, UNKNOWN);
        }
        section[(y & 15) << 8 | (z & 15) << 4 | x & 15] = (byte) result;
    }

    /**
     * Blocks of mods can decide whether mobs can walk through them by anything, for example by their tile entity. Those
     * have to be asked every time, and only by the thread which is ticking them.
     */
    static boolean isVanilla(Block block) {
        return VANILLA.get(block.getClass());
    }

    private static final ClassValue<Boolean> VANILLA = new ClassValue<>() {

        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> c = type; c != null && c != Block.class; c = c.getSuperclass()) {
                if (c.getName()
                    .startsWith("net.minecraft.")) continue;
                if (declares(c, "getBlocksMovement") || declares(c, "func_149655_b")) return false;
            }
            return true;
        }

        private boolean declares(Class<?> type, String method) {
            try {
                type.getDeclaredMethod(method, IBlockAccess.class, int.class, int.class, int.class);
                return true;
            } catch (NoSuchMethodException e) {
                return false;
            } catch (LinkageError e) {
                return true; // It refers to something which isn't installed, so nothing can be said about it.
            }
        }
    };
}

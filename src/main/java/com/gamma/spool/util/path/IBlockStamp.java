package com.gamma.spool.util.path;

/**
 * Implemented by {@link net.minecraft.world.chunk.Chunk} and
 * {@link net.minecraft.world.chunk.storage.ExtendedBlockStorage}.
 */
public interface IBlockStamp {

    /** @return a number which changes with every block that changes in it. No other one ever has the same. */
    long spool$getBlockStamp();
}

package com.gamma.spool.compat.hbm;

/**
 * HBM passes the metadata of the chunk which is generated right now on to its generators. Every dimension can generate
 * at the same time, so every thread needs its own.
 */
public final class BlockMetas {

    public static final ThreadLocal<byte[]> CURRENT = new ThreadLocal<>();

    private BlockMetas() {}
}

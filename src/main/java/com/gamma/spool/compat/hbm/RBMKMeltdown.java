package com.gamma.spool.compat.hbm;

import java.util.HashSet;

import com.hbm.tileentity.machine.rbmk.TileEntityRBMKBase;

import api.hbm.fluidmk2.FluidNetMK2;

/**
 * The parts of the reactor which is melting down. HBM has one static set for these, but every meltdown starts and ends
 * in one method, so each thread gets its own.
 */
public final class RBMKMeltdown {

    private static final ThreadLocal<RBMKMeltdown> CURRENT = ThreadLocal.withInitial(RBMKMeltdown::new);

    public final HashSet<TileEntityRBMKBase> columns = new HashSet<>();
    public final HashSet<FluidNetMK2> pipes = new HashSet<>();

    private RBMKMeltdown() {}

    public static RBMKMeltdown get() {
        return CURRENT.get();
    }
}

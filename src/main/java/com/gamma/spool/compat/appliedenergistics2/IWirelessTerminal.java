package com.gamma.spool.compat.appliedenergistics2;

import org.jetbrains.annotations.Nullable;

import appeng.api.networking.IGrid;

public interface IWirelessTerminal {

    /** @return the network which this terminal shows */
    @Nullable
    IGrid spool$getTargetGrid();
}

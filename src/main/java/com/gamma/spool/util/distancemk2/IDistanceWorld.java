package com.gamma.spool.util.distancemk2;

import net.minecraft.tileentity.TileEntity;

import com.gamma.spool.util.LightLock;

/** Implemented by {@link net.minecraft.world.World}, so this state can't outlive its world. */
public interface IDistanceWorld {

    TickBatch spool$getTickBatch();

    LightLock spool$getLightLock();

    /** Has to be called after a tile entity of this world got its position. */
    void spool$onTileEntityMoved(TileEntity tile);
}

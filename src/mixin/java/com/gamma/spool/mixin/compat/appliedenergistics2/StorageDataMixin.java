package com.gamma.spool.mixin.compat.appliedenergistics2;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.gamma.spool.api.annotations.Synchronize;

import appeng.me.GridStorage;

/** Gives out the IDs under which networks are saved, two networks must never get the same one. */
@Mixin(targets = "appeng.core.worlddata.StorageData", remap = false)
public abstract class StorageDataMixin {

    @Shadow
    @Synchronize(on = "this")
    public abstract GridStorage getGridStorage(long storageID);

    @Shadow
    @Synchronize(on = "this")
    public abstract GridStorage getNewGridStorage();

    @Shadow
    @Synchronize(on = "this")
    public abstract long nextGridStorage();

    @Shadow
    @Synchronize(on = "this")
    public abstract void destroyGridStorage(long id);

    @Shadow
    @Synchronize(on = "this")
    public abstract int getNextOrderedValue(String name);
}

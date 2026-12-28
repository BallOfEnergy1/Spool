package com.gamma.spool.mixin.minecraft;

import java.util.Map;

import net.minecraft.world.WorldSavedData;
import net.minecraft.world.storage.MapStorage;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.gamma.spool.api.annotations.Synchronize;

/**
 * All dimensions share the storage of the overworld.
 */
@Mixin(MapStorage.class)
public abstract class MapStorageMixin {

    @Shadow
    private Map<String, WorldSavedData> loadedDataMap;

    @Shadow
    @Synchronize(on = "Lnet/minecraft/world/storage/MapStorage;loadedDataMap:Ljava/util/Map;")
    public abstract WorldSavedData loadData(Class<? extends WorldSavedData> type, String name);

    @Shadow
    @Synchronize(on = "Lnet/minecraft/world/storage/MapStorage;loadedDataMap:Ljava/util/Map;")
    public abstract void setData(String name, WorldSavedData data);

    @Shadow
    @Synchronize(on = "Lnet/minecraft/world/storage/MapStorage;loadedDataMap:Ljava/util/Map;")
    public abstract int getUniqueDataId(String prefix);
}

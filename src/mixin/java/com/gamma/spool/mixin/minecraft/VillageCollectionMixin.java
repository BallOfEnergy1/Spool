package com.gamma.spool.mixin.minecraft;

import net.minecraft.village.VillageCollection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.gamma.spool.api.annotations.Synchronize;

@Mixin(VillageCollection.class)
public abstract class VillageCollectionMixin {

    /** Called by every villager, so from many threads with distance threading. The rest only runs between the ticks. */
    @Shadow
    @Synchronize(on = "Lnet/minecraft/village/VillageCollection;villagerPositionsList:Ljava/util/List;")
    public abstract void addVillagerPosition(int p_75551_1_, int p_75551_2_, int p_75551_3_);
}

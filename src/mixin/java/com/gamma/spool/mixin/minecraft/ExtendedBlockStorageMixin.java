package com.gamma.spool.mixin.minecraft;

import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.block.Block;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.spool.api.annotations.Synchronize;
import com.gamma.spool.util.path.IBlockStamp;
import com.gamma.spool.util.randomtick.BlockChanges;

@Mixin(value = ExtendedBlockStorage.class, priority = 1001)
public abstract class ExtendedBlockStorageMixin implements IBlockStamp {

    @Unique
    private static final AtomicInteger spool$sectionCount = new AtomicInteger();

    /** A number for this section in the upper half, and how often its blocks have changed in the lower half. */
    @Unique
    private long spool$blockStamp = (long) spool$sectionCount.incrementAndGet() << 32;

    @Override
    public long spool$getBlockStamp() {
        return spool$blockStamp;
    }

    // This is done here and not in Chunk, as some mods change blocks without it (nuclear explosions of HBM do).
    @Inject(
        method = { "func_150818_a", "setExtBlockMetadata", "setBlockLSBArray", "setBlockMSBArray",
            "setBlockMetadataArray" },
        at = @At("RETURN"))
    private void onBlocksChanged(CallbackInfo ci) {
        spool$blockStamp++;
        BlockChanges.record((ExtendedBlockStorage) (Object) this);
    }

    @Shadow
    @Synchronize(on = "Lnet/minecraft/world/chunk/storage/ExtendedBlockStorage;blockLSBArray:[B")
    public abstract Block getBlockByExtId(int p_150819_1_, int p_150819_2_, int p_150819_3_);

    @Shadow
    @Synchronize(on = "Lnet/minecraft/world/chunk/storage/ExtendedBlockStorage;blockLSBArray:[B")
    public abstract void func_150818_a(int p_150818_1_, int p_150818_2_, int p_150818_3_, Block p_150818_4_);

    @Shadow
    @Synchronize(on = "Lnet/minecraft/world/chunk/storage/ExtendedBlockStorage;blockLSBArray:[B")
    public abstract boolean getNeedsRandomTick();

    @Shadow
    @Synchronize(on = "Lnet/minecraft/world/chunk/storage/ExtendedBlockStorage;blockLSBArray:[B")
    public abstract boolean isEmpty();
}

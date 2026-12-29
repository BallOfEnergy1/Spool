package com.gamma.spool.mixin.compat.hbm;

import net.minecraftforge.event.terraingen.ChunkProviderEvent;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.spool.compat.hbm.BlockMetas;
import com.hbm.world.gen.MapGenChainloader;

/** @see BlockMetas */
@Mixin(value = MapGenChainloader.MapGenEventHandler.class, remap = false)
public abstract class MapGenEventHandlerMixin {

    /** HBM replaces arrays with 256 entries by its own, which none of the dimensions of the game or HBM use. */
    @Inject(method = "storeLatestBlockMeta", at = @At("HEAD"), cancellable = true)
    private void spool$storeMetas(ChunkProviderEvent.ReplaceBiomeBlocks event, CallbackInfo ci) {
        if (event.metaArray.length == 256) {
            BlockMetas.CURRENT.remove();
            return;
        }
        BlockMetas.CURRENT.set(event.metaArray);
        ci.cancel();
    }
}

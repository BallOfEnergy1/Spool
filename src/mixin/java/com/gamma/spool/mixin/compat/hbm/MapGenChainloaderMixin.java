package com.gamma.spool.mixin.compat.hbm;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gamma.spool.compat.hbm.BlockMetas;
import com.hbm.world.gen.MapGenBaseMeta;
import com.hbm.world.gen.MapGenChainloader;

/** @see BlockMetas */
@Mixin(value = MapGenChainloader.class, remap = false)
public abstract class MapGenChainloaderMixin {

    @Redirect(
        method = "func_151539_a",
        at = @At(value = "INVOKE", target = "Lcom/hbm/world/gen/MapGenBaseMeta;setMetas([B)V"))
    private void spool$setMetas(MapGenBaseMeta generator, byte[] shared) {
        byte[] metas = BlockMetas.CURRENT.get();
        generator.setMetas(metas != null ? metas : shared);
    }
}

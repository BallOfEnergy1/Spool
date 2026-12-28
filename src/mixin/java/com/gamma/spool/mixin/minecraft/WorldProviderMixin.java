package com.gamma.spool.mixin.minecraft;

import net.minecraft.world.World;
import net.minecraft.world.WorldProvider;
import net.minecraft.world.WorldServer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(WorldProvider.class)
public abstract class WorldProviderMixin {

    /**
     * Hodgepodge blocks chunk generation during the server tick (`preventEntityChunkLoading`), which is also when
     * players log in and respawn. A spawn point in a chunk that isn't generated yet would then find an empty chunk with
     * no ground, putting the player at y = -1. Loading the chunk directly isn't affected by that block.
     */
    @Redirect(
        method = "getRandomizedSpawnPoint",
        remap = false,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getTopSolidOrLiquidBlock(II)I", remap = true))
    private int spool$loadSpawnChunk(World world, int x, int z) {
        if (world instanceof WorldServer server) server.theChunkProviderServer.loadChunk(x >> 4, z >> 4);
        return world.getTopSolidOrLiquidBlock(x, z);
    }
}

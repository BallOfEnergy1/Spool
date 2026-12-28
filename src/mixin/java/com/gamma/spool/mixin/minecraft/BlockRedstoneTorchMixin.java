package com.gamma.spool.mixin.minecraft;

import net.minecraft.block.BlockRedstoneTorch;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import com.gamma.spool.util.RedstoneTorchBurnout;

@Mixin(BlockRedstoneTorch.class)
public abstract class BlockRedstoneTorchMixin {

    /**
     * @author BallOfEnergy01
     * @reason Vanilla uses one map and list for all worlds, which can't be used by more than one thread. Its map stays
     *         empty now, so there is nothing else to change in here.
     */
    @Overwrite
    private boolean func_150111_a(World world, int x, int y, int z, boolean add) {
        return RedstoneTorchBurnout.isBurnedOut(world, x, y, z, add);
    }
}

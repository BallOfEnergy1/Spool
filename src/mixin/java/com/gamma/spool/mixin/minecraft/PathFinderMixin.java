package com.gamma.spool.mixin.minecraft;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.pathfinding.PathEntity;
import net.minecraft.pathfinding.PathFinder;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gamma.spool.util.path.PathSearch;

/** Finds the same paths as vanilla, but only checks everything once. */
@Mixin(PathFinder.class)
public abstract class PathFinderMixin {

    @Shadow
    private boolean isWoddenDoorAllowed;

    @Shadow
    private boolean isMovementBlockAllowed;

    @Shadow
    private boolean isPathingInWater;

    @Shadow
    protected abstract PathEntity addToPath(Entity entity, PathPoint start, PathPoint end, PathPoint size,
        float maxDistance);

    @Redirect(
        method = "createEntityPathTo(Lnet/minecraft/entity/Entity;DDDF)Lnet/minecraft/pathfinding/PathEntity;",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/pathfinding/PathFinder;addToPath(Lnet/minecraft/entity/Entity;Lnet/minecraft/pathfinding/PathPoint;Lnet/minecraft/pathfinding/PathPoint;Lnet/minecraft/pathfinding/PathPoint;F)Lnet/minecraft/pathfinding/PathEntity;"))
    private PathEntity findPath(PathFinder instance, Entity entity, PathPoint start, PathPoint end, PathPoint size,
        float maxDistance) {
        // Subclasses of mods could check positions differently.
        if (instance.getClass() != PathFinder.class) return addToPath(entity, start, end, size, maxDistance);
        return PathSearch.get()
            .find(entity, start, end, size, maxDistance, isPathingInWater, isMovementBlockAllowed, isWoddenDoorAllowed);
    }

    @Redirect(
        method = "func_82565_a",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getBlock(III)Lnet/minecraft/block/Block;"))
    private static Block getBlock(World world, int x, int y, int z, Entity entity, int startX, int startY, int startZ,
        PathPoint size, boolean avoidWater, boolean breakDoors, boolean enterDoors) {
        if (size instanceof PathSearch.SingleBlock single) return single.getBlock(world, x, y, z);
        return world.getBlock(x, y, z);
    }
}

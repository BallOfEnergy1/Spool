package com.gamma.spool.mixin.minecraft;

import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.ai.EntityAITasks;
import net.minecraft.pathfinding.PathEntity;
import net.minecraft.pathfinding.PathNavigate;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gamma.spool.util.path.IMobTasks;
import com.gamma.spool.util.path.IPathNavigate;
import com.gamma.spool.util.path.IPathTask;
import com.gamma.spool.util.path.MobPath;

@Mixin(PathNavigate.class)
public abstract class PathNavigateMixin implements IPathNavigate {

    @Shadow
    private EntityLiving theEntity;

    @Shadow
    private World worldObj;

    @Shadow
    private boolean canPassOpenWoodenDoors;

    @Shadow
    private boolean canPassClosedWoodenDoors;

    @Shadow
    private boolean avoidsWater;

    @Shadow
    private boolean canSwim;

    @Shadow
    public abstract float getPathSearchRange();

    @Shadow
    protected abstract boolean canNavigate();

    @Unique
    private MobPath spool$path;

    @Redirect(
        method = "getPathToEntityLiving",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/World;getPathEntityToEntity(Lnet/minecraft/entity/Entity;Lnet/minecraft/entity/Entity;FZZZZ)Lnet/minecraft/pathfinding/PathEntity;"))
    private PathEntity reusePath(World world, Entity mob, Entity target, float range, boolean enterDoors,
        boolean breakDoors, boolean avoidWater, boolean canSwim) {
        if (world.isRemote)
            return world.getPathEntityToEntity(mob, target, range, enterDoors, breakDoors, avoidWater, canSwim);
        if (spool$path == null) spool$path = new MobPath(theEntity);
        return spool$path.request(world, target, range, enterDoors, breakDoors, avoidWater, canSwim);
    }

    @Override
    public MobPath spool$getNextPath() {
        MobPath path = spool$path;
        if (path == null || !path.isExpensive()) return null;
        if (!path.isRequestedEveryTick()) {
            EntityLivingBase target = theEntity.getAttackTarget();
            if (target == null || !target.isEntityAlive() || !spool$isAttackPathDue(target)) return null;
            path.setRequest(
                target,
                getPathSearchRange(),
                canPassOpenWoodenDoors,
                canPassClosedWoodenDoors,
                avoidsWater,
                canSwim);
        }
        return !canNavigate() || path.isKnown(worldObj) ? null : path;
    }

    @Unique
    private boolean spool$isAttackPathDue(EntityLivingBase target) {
        IMobTasks tasks = (IMobTasks) theEntity.tasks;
        List<EntityAITasks.EntityAITaskEntry> entries = theEntity.tasks.taskEntries;
        for (int i = 0; i < entries.size(); i++) {
            EntityAITasks.EntityAITaskEntry entry = entries.get(i);
            if (!(entry.action instanceof IPathTask task)) continue;
            boolean executing = tasks.spool$isExecuting(entry);
            if ((executing || tasks.spool$canStartNext()) && task.spool$isPathDue(target, executing)) return true;
        }
        return false;
    }
}

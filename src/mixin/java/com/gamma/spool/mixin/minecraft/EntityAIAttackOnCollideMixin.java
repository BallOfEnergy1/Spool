package com.gamma.spool.mixin.minecraft;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityCreature;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.ai.EntityAIAttackOnCollide;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.gamma.spool.util.path.IPathTask;

@Mixin(EntityAIAttackOnCollide.class)
public abstract class EntityAIAttackOnCollideMixin implements IPathTask {

    @Shadow
    EntityCreature attacker;

    @Shadow
    boolean longMemory;

    @Shadow
    Class<? extends Entity> classTarget;

    /** Ticks until it searches for a path again. */
    @Shadow
    private int field_75445_i;

    // Where the target was the last time.
    @Shadow
    private double field_151497_i;

    @Shadow
    private double field_151495_j;

    @Shadow
    private double field_151496_k;

    @Override
    public boolean spool$isPathDue(EntityLivingBase target, boolean executing) {
        if (field_75445_i > 1) return false;
        if (classTarget != null && !classTarget.isAssignableFrom(target.getClass())) return false;
        if (!executing) return true;
        // It also does so by chance when the target hasn't moved, but that can't be known.
        if ((field_151497_i != 0 || field_151495_j != 0 || field_151496_k != 0)
            && target.getDistanceSq(field_151497_i, field_151495_j, field_151496_k) < 1) return false;
        return longMemory || attacker.getEntitySenses()
            .canSee(target);
    }
}

package com.gamma.spool.util.path;

import net.minecraft.entity.EntityLivingBase;

/** Implemented by {@link net.minecraft.entity.ai.EntityAIAttackOnCollide}. */
public interface IPathTask {

    /**
     * @param executing whether this task was already started, otherwise it's about to be
     * @return whether this task will look for a path to this target in the next tick
     */
    boolean spool$isPathDue(EntityLivingBase target, boolean executing);
}

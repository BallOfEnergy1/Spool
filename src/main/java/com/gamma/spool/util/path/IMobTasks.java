package com.gamma.spool.util.path;

import net.minecraft.entity.ai.EntityAITasks;

/** Implemented by {@link EntityAITasks}. */
public interface IMobTasks {

    boolean spool$isExecuting(EntityAITasks.EntityAITaskEntry task);

    /** @return whether other tasks can start in the next tick. This is only checked every few ticks. */
    boolean spool$canStartNext();
}

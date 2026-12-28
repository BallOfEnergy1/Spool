package com.gamma.spool.mixin.minecraft;

import java.util.List;

import net.minecraft.entity.ai.EntityAITasks;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.gamma.spool.util.path.IMobTasks;

@Mixin(EntityAITasks.class)
public abstract class EntityAITasksMixin implements IMobTasks {

    @Shadow
    private List<EntityAITasks.EntityAITaskEntry> executingTaskEntries;

    @Shadow
    private int tickCount;

    @Shadow
    private int tickRate;

    @Override
    public boolean spool$isExecuting(EntityAITasks.EntityAITaskEntry task) {
        return executingTaskEntries.contains(task);
    }

    @Override
    public boolean spool$canStartNext() {
        return tickCount % tickRate == 0;
    }
}

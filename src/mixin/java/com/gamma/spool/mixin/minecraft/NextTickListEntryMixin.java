package com.gamma.spool.mixin.minecraft;

import java.util.concurrent.atomic.AtomicLong;

import net.minecraft.world.NextTickListEntry;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NextTickListEntry.class)
public abstract class NextTickListEntryMixin {

    @Unique
    private static final AtomicLong spool$nextId = new AtomicLong();

    @Shadow
    private long tickEntryID;

    /**
     * Vanilla uses a normal static field to count these, so two threads can get the same ID. Entries for the same time
     * are
     * only told apart by it, so one of them would be lost.
     */
    @Inject(method = "<init>", at = @At("RETURN"))
    private void onInit(CallbackInfo ci) {
        tickEntryID = spool$nextId.getAndIncrement();
    }
}

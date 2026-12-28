package com.gamma.spool.mixin.minecraft;

import net.minecraft.world.World;
import net.minecraftforge.event.world.WorldEvent;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gamma.spool.util.BusLatch;

import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.EventBus;
import cpw.mods.fml.common.gameevent.TickEvent;

@Mixin(value = EventBus.class, remap = false)
public abstract class EventBusMixin {

    @Inject(method = "post", at = @At("HEAD"))
    public void postHead(Event event, CallbackInfoReturnable<Boolean> cir) {
        if (event instanceof WorldEvent we) {
            // these already skip on clients (world.isRemote)
            if (we instanceof WorldEvent.Load) BusLatch.onWorldLoad(we.world);
            else if (we instanceof WorldEvent.Unload) BusLatch.onWorldUnload(we.world);
        }
        World world = spool$getServerWorld(event);
        if (world != null) BusLatch.preEvent(event.getClass(), world.provider.dimensionId);
    }

    @Inject(method = "post", at = @At("RETURN"))
    public void postReturn(Event event, CallbackInfoReturnable<Boolean> cir) {
        spool$openLatches(event);
    }

    /**
     * If a listener throws something, then there is no return. The dimension would wait for this event forever if the
     * exception is caught by somebody.
     */
    @Inject(
        method = "post",
        at = @At(
            value = "INVOKE",
            target = "Lcpw/mods/fml/common/eventhandler/IEventExceptionHandler;handleException(Lcpw/mods/fml/common/eventhandler/EventBus;Lcpw/mods/fml/common/eventhandler/Event;[Lcpw/mods/fml/common/eventhandler/IEventListener;ILjava/lang/Throwable;)V"))
    public void postException(Event event, CallbackInfoReturnable<Boolean> cir) {
        spool$openLatches(event);
    }

    @Unique
    private static void spool$openLatches(Event event) {
        World world = spool$getServerWorld(event);
        if (world != null) BusLatch.postEvent(event.getClass(), world.provider.dimensionId);
    }

    /** This is done for every event, so it can't be anything expensive. */
    @Unique
    private static World spool$getServerWorld(Event event) {
        World world = null;
        if (event instanceof WorldEvent we) world = we.world;
        else if (event instanceof TickEvent.WorldTickEvent wte) world = wte.world;
        return world == null || world.isRemote ? null : world;
    }
}

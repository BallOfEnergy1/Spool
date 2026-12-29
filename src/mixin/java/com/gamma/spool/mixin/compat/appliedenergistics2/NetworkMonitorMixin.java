package com.gamma.spool.mixin.compat.appliedenergistics2;

import java.util.ArrayDeque;
import java.util.Deque;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import appeng.me.cache.NetworkMonitor;

/** This list is the stack of the changes which are being handled right now, which only makes sense for one thread. */
@Mixin(value = NetworkMonitor.class, remap = false)
public abstract class NetworkMonitorMixin {

    @Unique
    private static final ThreadLocal<Deque<NetworkMonitor<?>>> spool$depth = ThreadLocal.withInitial(ArrayDeque::new);

    @Redirect(
        method = "postChange",
        at = @At(
            value = "FIELD",
            opcode = Opcodes.GETSTATIC,
            target = "Lappeng/me/cache/NetworkMonitor;GLOBAL_DEPTH:Ljava/util/Deque;"))
    private Deque<NetworkMonitor<?>> spool$getDepth() {
        return spool$depth.get();
    }
}

package com.gamma.spool.mixin.compat.gtnhlib;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gamma.spool.util.BlockScratch;

/**
 * Hodgepodge uses this instead of vanilla's leaf decay. It searches for a log with two static arrays, so it can't be
 * used by more than one thread. Older versions of GTNHLib don't have this class.
 */
@Pseudo
@Mixin(targets = "com.gtnewhorizon.gtnhlib.blocks.util.BFSLeafDecay", remap = false)
public abstract class BFSLeafDecayMixin {

    @Shadow
    @Final
    private static boolean[] visited;

    @Shadow
    @Final
    private static int[] queue;

    @Redirect(
        method = "isConnectedToLog",
        at = @At(
            value = "FIELD",
            target = "Lcom/gtnewhorizon/gtnhlib/blocks/util/BFSLeafDecay;visited:[Z",
            opcode = Opcodes.GETSTATIC),
        require = 0)
    private static boolean[] getVisited() {
        boolean[] own = BlockScratch.BFS_VISITED.get();
        if (own == null) BlockScratch.BFS_VISITED.set(own = new boolean[visited.length]);
        return own;
    }

    @Redirect(
        method = "isConnectedToLog",
        at = @At(
            value = "FIELD",
            target = "Lcom/gtnewhorizon/gtnhlib/blocks/util/BFSLeafDecay;queue:[I",
            opcode = Opcodes.GETSTATIC),
        require = 0)
    private static int[] getQueue() {
        int[] own = BlockScratch.BFS_QUEUE.get();
        if (own == null) BlockScratch.BFS_QUEUE.set(own = new int[queue.length]);
        return own;
    }
}

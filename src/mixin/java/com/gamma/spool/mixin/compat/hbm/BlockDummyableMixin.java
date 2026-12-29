package com.gamma.spool.mixin.compat.hbm;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import net.minecraft.entity.player.EntityPlayer;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.hbm.blocks.BlockDummyable;

/** Every multiblock looks for its core with one list, which all machines of the same type share. */
@SuppressWarnings("rawtypes")
@Mixin(value = BlockDummyable.class, remap = false)
public abstract class BlockDummyableMixin {

    @Unique
    private static final ThreadLocal<List> spool$positions = ThreadLocal.withInitial(ArrayList::new);

    @Shadow
    private List<EntityPlayer> internalPlayers;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void spool$onInit(CallbackInfo ci) {
        internalPlayers = new CopyOnWriteArrayList<>();
    }

    @Redirect(
        method = { "findCore", "findCoreRec" },
        at = @At(
            value = "FIELD",
            target = "Lcom/hbm/blocks/BlockDummyable;positions:Ljava/util/List;",
            opcode = Opcodes.GETFIELD))
    private List spool$getPositions(BlockDummyable instance) {
        return spool$positions.get();
    }
}

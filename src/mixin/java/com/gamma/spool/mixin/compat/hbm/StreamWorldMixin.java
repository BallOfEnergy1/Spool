package com.gamma.spool.mixin.compat.hbm;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.gamma.spool.api.annotations.Synchronize;
import com.hbm.handler.neutron.NeutronNode;
import com.hbm.handler.neutron.NeutronNodeWorld;
import com.hbm.handler.neutron.NeutronStream;
import com.hbm.util.fauxpointtwelve.BlockPos;

/** Everything else is only used by the server thread, while nothing is ticking. */
@Mixin(value = NeutronNodeWorld.StreamWorld.class, remap = false)
public abstract class StreamWorldMixin {

    @Shadow
    @Synchronize(on = "this")
    public abstract void addStream(NeutronStream stream);

    @Shadow
    @Synchronize(on = "this")
    public abstract NeutronNode getNode(BlockPos pos);

    @Shadow
    @Synchronize(on = "this")
    public abstract void addNode(NeutronNode node);

    @Shadow
    @Synchronize(on = "this")
    public abstract void removeNode(BlockPos pos);
}

package com.gamma.spool.mixin.compat.appliedenergistics2;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.gamma.spool.compat.appliedenergistics2.IWirelessTerminal;

import appeng.api.networking.IGrid;
import appeng.helpers.WirelessTerminalGuiObject;

@Mixin(value = WirelessTerminalGuiObject.class, remap = false)
public abstract class WirelessTerminalGuiObjectMixin implements IWirelessTerminal {

    @Shadow
    private IGrid targetGrid;

    @Override
    public IGrid spool$getTargetGrid() {
        return targetGrid;
    }
}

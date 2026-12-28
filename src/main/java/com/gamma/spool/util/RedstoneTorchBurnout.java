package com.gamma.spool.util;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.world.World;

import com.github.bsideup.jabel.Desugar;

/**
 * Remembers which redstone torches were turned off in the last 60 ticks, as vanilla does. Every world has its own list,
 * so dimensions don't wait for each other.
 */
public final class RedstoneTorchBurnout {

    private static final Map<World, ArrayDeque<Toggle>> WORLDS = new WeakHashMap<>();

    private RedstoneTorchBurnout() {}

    /**
     * @param add if the torch was turned off now.
     * @return if the torch was turned off too often, and burned out.
     */
    public static boolean isBurnedOut(World world, int x, int y, int z, boolean add) {
        ArrayDeque<Toggle> toggles;
        synchronized (WORLDS) {
            toggles = WORLDS.computeIfAbsent(world, w -> new ArrayDeque<>());
        }

        long time = world.getTotalWorldTime();
        synchronized (toggles) {
            while (!toggles.isEmpty() && time - toggles.peekFirst().time > 60L) toggles.removeFirst();
            if (add) toggles.addLast(new Toggle(x, y, z, time));

            int amount = 0;
            for (Toggle toggle : toggles) {
                if (toggle.x == x && toggle.y == y && toggle.z == z && ++amount >= 8) return true;
            }
            return false;
        }
    }

    @Desugar
    private record Toggle(int x, int y, int z, long time) {}
}

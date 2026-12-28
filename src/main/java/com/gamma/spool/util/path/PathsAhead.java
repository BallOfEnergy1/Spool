package com.gamma.spool.util.path;

import java.util.Arrays;

import net.minecraft.entity.EntityLiving;
import net.minecraft.world.World;

import com.gamma.spool.config.ThreadsConfig;
import com.gamma.spool.thread.ManagerNames;
import com.gamma.spool.util.concurrent.LookAhead;

/**
 * Threaded entity AI. The AI of a mob moves it, attacks others and changes blocks, so it can only run while that mob is
 * ticked. Nearly all of its time goes into searching for paths though, and that only looks at the world. So the paths
 * which mobs are about to need are searched by many threads right before the mobs are ticked, if they are expensive.
 * Each mob still does everything itself, at the same time and in the same order as in vanilla, but finds its path
 * ready.
 *
 * @see MobPath
 */
public final class PathsAhead {

    private static final LookAhead LOOK_AHEAD = new LookAhead(
        ManagerNames.ENTITY_AI,
        ThreadsConfig::isEntityAIThreadingEnabled,
        1);

    private PathsAhead() {}

    /**
     * Must be called by the thread which is about to tick these entities, while nothing around them is ticking.
     *
     * @param entities may also contain others
     */
    public static void search(World world, Object[] entities, int size) {
        if (!LOOK_AHEAD.isEnabled(world)) return;

        MobPath[] paths = null;
        int count = 0;
        long cost = 0;
        for (int i = 0; i < size; i++) {
            if (!(entities[i] instanceof EntityLiving mob) || mob.isDead) continue;
            if (!(mob.getNavigator() instanceof IPathNavigate navigator)) continue;
            MobPath path;
            try {
                path = navigator.spool$getNextPath();
            } catch (Exception e) {
                continue; // This will happen again when the mob is ticked, and is reported there.
            }
            if (path == null) continue;
            if (paths == null) paths = new MobPath[16];
            else if (count == paths.length) paths = Arrays.copyOf(paths, count * 2);
            paths[count++] = path;
            cost += path.getCost();
        }
        if (count == 0) return;

        MobPath[] due = paths;
        LOOK_AHEAD.run(count, cost, i -> due[i].searchAhead(world));
    }
}

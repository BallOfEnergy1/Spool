package com.gamma.spool.util.path;

/** Implemented by {@link net.minecraft.pathfinding.PathNavigate}. */
public interface IPathNavigate {

    /**
     * @return the path which this mob is probably going to ask for in its next tick, or null if it won't ask for one,
     *         or that path is already known
     */
    MobPath spool$getNextPath();
}

package com.gamma.spool.core;

import java.util.EnumMap;
import java.util.Map;

import com.gamma.spool.api.annotations.SkipSpoolASMChecks;
import com.gamma.spool.config.ThreadManagerConfig;
import com.gamma.spool.config.ThreadsConfig;
import com.gamma.spool.thread.ForkThreadManager;
import com.gamma.spool.thread.IThreadManager;
import com.gamma.spool.thread.KeyedPoolThreadManager;
import com.gamma.spool.thread.LBKeyedPoolThreadManager;
import com.gamma.spool.thread.ManagerNames;
import com.gamma.spool.thread.TimedOperationThreadManager;
import com.gamma.spool.util.caching.RegisteredCache;

@SkipSpoolASMChecks(SkipSpoolASMChecks.SpoolASMCheck.ALL)
public class SpoolManagerOrchestrator {

    public static final Map<ManagerNames, IThreadManager> REGISTERED_THREAD_MANAGERS = new EnumMap<>(
        ManagerNames.class);

    public static final Map<ManagerNames, RegisteredCache> REGISTERED_CACHES = new EnumMap<>(ManagerNames.class);

    static void startPools() {

        REGISTERED_THREAD_MANAGERS.put(
            ManagerNames.THREAD_MANAGER_TIMER,
            new TimedOperationThreadManager(ManagerNames.THREAD_MANAGER_TIMER.getName(), 1));
        SpoolLogger.info("Thread manager timer initialized.");

        if (ThreadsConfig.isDimensionThreadingEnabled()) {

            REGISTERED_THREAD_MANAGERS.put(ManagerNames.DIMENSION, createDimensionManager());
            SpoolLogger.info("Dimension manager initialized.");
        }

        if (ThreadsConfig.isEntityAIThreadingEnabled()) {
            REGISTERED_THREAD_MANAGERS.put(
                ManagerNames.ENTITY_AI,
                new ForkThreadManager(ManagerNames.ENTITY_AI.getName(), ThreadsConfig.entityAIMaxThreads));
            SpoolLogger.info("Entity AI manager initialized.");
        }

        if (ThreadsConfig.isRandomTickThreadingEnabled()) {
            REGISTERED_THREAD_MANAGERS.put(
                ManagerNames.RANDOM_TICKS,
                new ForkThreadManager(ManagerNames.RANDOM_TICKS.getName(), ThreadsConfig.randomTickMaxThreads));
            SpoolLogger.info("Random tick manager initialized.");
        }
    }

    private static KeyedPoolThreadManager createDimensionManager() {
        String name = ManagerNames.DIMENSION.getName();
        int threads = ThreadsConfig.dimensionMaxThreads;
        return ThreadManagerConfig.useLoadBalancingDimensionThreadManager ? new LBKeyedPoolThreadManager(name, threads)
            : new KeyedPoolThreadManager(name, threads);
    }

    /**
     * Applies the `useLoadBalancingDimensionThreadManager` config option, which can be changed in-game. This is only
     * done by the server thread and between two ticks, as the old manager could still be ticking dimensions otherwise.
     */
    public static void updateDimensionManager() {
        IThreadManager manager = REGISTERED_THREAD_MANAGERS.get(ManagerNames.DIMENSION);
        if (manager == null || manager instanceof LBKeyedPoolThreadManager
            == ThreadManagerConfig.useLoadBalancingDimensionThreadManager) return;

        manager.waitUntilAllTasksDone();
        manager.terminatePool();
        KeyedPoolThreadManager replacement = createDimensionManager();
        replacement.startPool();
        REGISTERED_THREAD_MANAGERS.put(ManagerNames.DIMENSION, replacement);
        SpoolLogger.info(
            "Replaced dimension thread manager, load-balancing: "
                + ThreadManagerConfig.useLoadBalancingDimensionThreadManager);
    }
}

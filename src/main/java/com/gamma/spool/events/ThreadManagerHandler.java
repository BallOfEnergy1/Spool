package com.gamma.spool.events;

import static com.gamma.spool.core.SpoolManagerOrchestrator.REGISTERED_THREAD_MANAGERS;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import net.minecraft.server.MinecraftServer;

import com.gamma.spool.config.ThreadManagerConfig;
import com.gamma.spool.core.SpoolLogger;
import com.gamma.spool.core.SpoolManagerOrchestrator;
import com.gamma.spool.thread.IThreadManager;
import com.gamma.spool.thread.ManagerNames;
import com.gamma.spool.thread.TimedOperationThreadManager;
import com.gtnewhorizon.gtnhlib.eventbus.EventBusSubscriber;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

@EventBusSubscriber
public class ThreadManagerHandler {

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            SpoolManagerOrchestrator.updateDimensionManager();
            checkManagers();
        }
    }

    private static void checkManagers() {
        // Every x ticks, update the pool (balance and such).
        if (ThreadManagerConfig.automaticallyDisableNonPerformantManagers && MinecraftServer.getServer()
            .getTickCounter() % ThreadManagerConfig.nonPerformantManagerCheckFrequency == 0) {

            for (Map.Entry<ManagerNames, IThreadManager> entry : REGISTERED_THREAD_MANAGERS.entrySet()) {
                IThreadManager manager = entry.getValue();
                ManagerNames managerName = entry.getKey();

                // Also don't stop the manager controlling when managers get restarted lmao
                if (managerName.isSelfRegulating()) continue;

                // Automated checks
                long timeSaved = manager.getAvgTimeExecuting() - manager.getAvgTimeOverhead()
                    - manager.getAvgTimeWaiting();
                // If it's costing >1 ms on average, it shouldn't be running.
                if ((double) timeSaved / 1000000 < -1d) {
                    if (!manager.isPoolDisabled()) {
                        manager.disablePool();
                        SpoolLogger.debug(
                            "Disabled manager " + managerName
                                + " due to performance. It will be re-enabled after 10 seconds.");
                        // After 10 seconds, enable and allow to check again.
                        TimedOperationThreadManager totm = (TimedOperationThreadManager) REGISTERED_THREAD_MANAGERS
                            .get(ManagerNames.THREAD_MANAGER_TIMER);
                        totm.execute(manager::enablePool, 10000, TimeUnit.MILLISECONDS);
                    }
                }
            }
        }
    }
}

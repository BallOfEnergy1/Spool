package com.gamma.spool.thread;

public enum ManagerNames {

    DIMENSION("dimensionManager"),
    DISTANCE("distanceManager"),
    ENTITY_AI("entityAIManager", true),
    RANDOM_TICKS("randomTickManager", true),
    THREAD_MANAGER_TIMER("threadManagerTimer", true);

    final String name;
    final boolean selfRegulating;

    ManagerNames(String name) {
        this(name, false);
    }

    ManagerNames(String name, boolean selfRegulating) {
        this.name = name;
        this.selfRegulating = selfRegulating;
    }

    /**
     * Whether it decides every time if there's enough to do for more than one thread, so it never has to be disabled
     * because of bad performance.
     */
    public boolean isSelfRegulating() {
        return selfRegulating;
    }

    public String getName() {
        return name;
    }
}

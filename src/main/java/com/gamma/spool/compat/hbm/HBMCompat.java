package com.gamma.spool.compat.hbm;

import com.hbm.util.ContaminationUtil;

/** Only use this if HBM is loaded. */
public class HBMCompat {

    /**
     * Until version X5911, the first call of this method fills the set of immune entities. That's done by any living
     * entity, so by many threads at once with distance threading. Nothing changes the set after it was filled, so that
     * just has to happen before anything is ticking. In newer versions there is no set, and this does nothing.
     */
    public static void fillImmuneEntities() {
        try {
            ContaminationUtil.isRadImmune(null);
        } catch (NullPointerException ignored) {
            // Expected, it needs the entity after filling the set.
        }
    }
}

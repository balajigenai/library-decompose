package com.zolkric.jarreconstructor.validation.repair;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** The acceptance rule for a repair attempt. Pure logic, so it can be tested without Maven or a decompiler. */
public final class RepairRules {
    private RepairRules() {}

    /**
     * A candidate's alternate source is accepted only if that file has fewer errors than before AND the files that were not
     * touched did not get more errors in total. If anything else regressed, nothing is accepted.
     */
    public static Set<String> accepted(Set<String> candidateFiles, Map<String, Integer> before, Map<String, Integer> after) {
        int otherBefore = 0, otherAfter = 0;
        for (Map.Entry<String, Integer> e : before.entrySet()) if (!candidateFiles.contains(e.getKey())) otherBefore += e.getValue();
        for (Map.Entry<String, Integer> e : after.entrySet()) if (!candidateFiles.contains(e.getKey())) otherAfter += e.getValue();
        if (otherAfter > otherBefore) return Set.of();
        Set<String> ok = new TreeSet<>();
        for (String f : candidateFiles) if (after.getOrDefault(f, 0) < before.getOrDefault(f, 0)) ok.add(f);
        return ok;
    }
}

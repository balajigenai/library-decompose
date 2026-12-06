package com.zolkric.jarreconstructor.analysis.detection;

import com.zolkric.jarreconstructor.analysis.metadata.ClassMetadata;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class JavaVersionDetector {
    private JavaVersionDetector() {}

    public static int maxMajor(List<ClassMetadata> classes) {
        return classes.stream().filter(c -> !c.internalName().equals("module-info")).mapToInt(ClassMetadata::majorVersion).max().orElse(0);
    }

    /** Java release for a class-file major version (52 -> 8, 61 -> 17, 65 -> 21). */
    public static int release(int major) { return major >= 45 ? Math.max(major - 44, 1) : 8; }

    /** Release used in the generated pom: at least 8, and never above what the validation JDK can target. */
    public static int pomRelease(int major, int maxSupported) { return Math.min(Math.max(release(major), 8), maxSupported); }

    public static Map<Integer, Integer> histogram(List<ClassMetadata> classes) {
        Map<Integer, Integer> h = new TreeMap<>();
        for (ClassMetadata c : classes) h.merge(release(c.majorVersion()), 1, Integer::sum);
        return h;
    }
}

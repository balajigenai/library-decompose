package com.zolkric.jarreconstructor.analysis.detection;

import com.zolkric.jarreconstructor.analysis.metadata.ClassMetadata;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class PackageDetector {
    private PackageDetector() {}

    public static Map<String, Integer> classesPerPackage(List<ClassMetadata> classes) {
        Map<String, Integer> m = new TreeMap<>();
        for (ClassMetadata c : classes) m.merge(c.packageName().isEmpty() ? "(default)" : c.packageName(), 1, Integer::sum);
        return m;
    }
}

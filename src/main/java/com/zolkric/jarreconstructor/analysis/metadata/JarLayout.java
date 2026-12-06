package com.zolkric.jarreconstructor.analysis.metadata;

import java.util.List;
import java.util.Map;

/** Structure of an uploaded JAR, derived from its entry list and manifest only (nothing is executed). */
public record JarLayout(JarType type, String classPrefix, String mainClass, String startClass, String springBootVersion,
                        boolean multiRelease, boolean signed, Map<String, String> manifest,
                        List<String> classEntries, List<String> nestedJarEntries, Map<Integer, Integer> versionedClassCounts,
                        List<String> embeddedPomPropertiesEntries, List<String> embeddedPomXmlEntries,
                        int entryCount, int resourceCount, int loaderClassCount, List<String> warnings) {
    public boolean springBoot() { return type == JarType.SPRING_BOOT; }
}

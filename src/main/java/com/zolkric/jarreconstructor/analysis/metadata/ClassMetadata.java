package com.zolkric.jarreconstructor.analysis.metadata;

import java.util.List;
import java.util.Set;

/** ASM-derived facts about one class file. {@code hostClass} is the top-level class whose .java file contains it. */
public record ClassMetadata(String internalName, String classFilePath, int majorVersion, String superName,
                            List<String> interfaces, int methodCount, int fieldCount, List<String> annotations,
                            Set<String> referencedTypes, boolean innerClass, boolean parseFailed, String hostClass) {
    public String packageName() {
        int i = internalName.lastIndexOf('/');
        return i < 0 ? "" : internalName.substring(0, i).replace('/', '.');
    }

    public String sourceRelativePath() { return hostClass + ".java"; }

    public String simpleHostName() {
        int i = hostClass.lastIndexOf('/');
        return i < 0 ? hostClass : hostClass.substring(i + 1);
    }
}

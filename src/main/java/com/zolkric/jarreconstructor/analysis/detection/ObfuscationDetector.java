package com.zolkric.jarreconstructor.analysis.detection;

import com.zolkric.jarreconstructor.analysis.metadata.ClassMetadata;
import java.util.List;

public final class ObfuscationDetector {
    private ObfuscationDetector() {}

    /** @return a warning text when most classes have 1-2 character names, otherwise null. */
    public static String detect(List<ClassMetadata> classes) {
        long top = classes.stream().filter(c -> !c.innerClass()).count();
        if (top < 20) return null;
        long shortNames = classes.stream().filter(c -> !c.innerClass()).filter(c -> {
            String n = c.internalName();
            String simple = n.substring(n.lastIndexOf('/') + 1);
            return simple.length() <= 2;
        }).count();
        if (shortNames * 2 > top) {
            return "Probable obfuscation: " + shortNames + " of " + top + " top-level classes have 1-2 character names. "
                    + "Decompiled source will be hard to read and may not compile; original names cannot be recovered.";
        }
        return null;
    }
}

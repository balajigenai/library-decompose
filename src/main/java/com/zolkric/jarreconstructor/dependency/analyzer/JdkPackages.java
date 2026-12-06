package com.zolkric.jarreconstructor.dependency.analyzer;

import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.lang.module.ModuleReference;
import java.util.HashMap;
import java.util.Map;

/** Package-to-module index of the JDK this process runs on. A class is a JDK class iff its package is in it. */
public final class JdkPackages {
    private static final Map<String, String> PACKAGE_TO_MODULE = build();

    private JdkPackages() {}

    private static Map<String, String> build() {
        Map<String, String> m = new HashMap<>();
        for (ModuleReference ref : ModuleFinder.ofSystem().findAll()) {
            ModuleDescriptor d = ref.descriptor();
            for (String p : d.packages()) m.put(p.replace('.', '/'), d.name());
        }
        return m;
    }

    /** @return module name, or null when the class does not belong to the JDK */
    public static String moduleOf(String internalName) {
        int i = internalName.lastIndexOf('/');
        if (i < 0) return null;
        return PACKAGE_TO_MODULE.get(internalName.substring(0, i));
    }
}

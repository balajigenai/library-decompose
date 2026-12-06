package com.zolkric.jarreconstructor.api.response;

public record ClassItem(String className, String packageName, Integer classVersion, String decompilationStatus,
                        String selectedEngine, String generatedSourcePath, String compilationStatus) {}

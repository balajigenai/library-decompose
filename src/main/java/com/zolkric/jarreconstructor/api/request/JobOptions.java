package com.zolkric.jarreconstructor.api.request;

public record JobOptions(String decompilerStrategy, String buildTool, boolean validationEnabled,
                         boolean fallbackEnabled, boolean includeNestedJars, boolean repair, int maxRepairClasses) {}

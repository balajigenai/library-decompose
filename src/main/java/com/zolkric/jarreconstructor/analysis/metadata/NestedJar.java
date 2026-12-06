package com.zolkric.jarreconstructor.analysis.metadata;

import java.nio.file.Path;

public record NestedJar(String entryName, String fileName, Path path, long size) {}

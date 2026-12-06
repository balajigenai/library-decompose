package com.zolkric.jarreconstructor.decompiler.api;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * @param classFiles class files relative to classesDir to decompile (hosts plus their inner classes); null = all
 */
public record DecompilationRequest(Path classesDir, List<Path> libraries, List<String> classFiles, Path outputDir,
                                   Path logFile, Duration timeout, int memoryMb, BooleanSupplier cancelled) {}

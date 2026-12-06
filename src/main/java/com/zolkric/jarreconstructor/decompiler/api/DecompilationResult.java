package com.zolkric.jarreconstructor.decompiler.api;

/** Process-level outcome only. Whether the generated source is usable is decided by SourceValidator. */
public record DecompilationResult(String engine, int exitCode, boolean timedOut, boolean cancelled, String error) {}

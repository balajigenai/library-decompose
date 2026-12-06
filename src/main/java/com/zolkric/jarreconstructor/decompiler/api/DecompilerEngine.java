package com.zolkric.jarreconstructor.decompiler.api;

public interface DecompilerEngine {
    DecompilationResult decompile(DecompilationRequest request);

    String getEngineName();

    boolean supports(DecompilationRequest request);
}

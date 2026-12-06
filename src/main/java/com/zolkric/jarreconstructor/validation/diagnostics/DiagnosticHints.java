package com.zolkric.jarreconstructor.validation.diagnostics;

import java.util.Optional;

/**
 * Plain-text advice for compile errors that typically come from decompilation, not from the original code.
 * Advice only: nothing here edits source.
 */
public final class DiagnosticHints {
    private DiagnosticHints() {}

    public static Optional<String> hint(String message) {
        if (message == null) return Optional.empty();
        String m = message;
        if (m.contains("java.lang.Object cannot be converted to") || m.contains("incompatible types: Object cannot be converted to"))
            return Optional.of("Likely a lost generic type argument. Add an explicit one, e.g. List.<Foo>of() or Collections.<Foo>emptyList(), "
                    + "or assign the expression to a typed local variable first.");
        if (m.contains("unreported exception"))
            return Optional.of("The decompiler lost a try/catch or throws clause. Add a throws declaration or catch the exception.");
        if (m.contains("might not have been initialized") || m.contains("might already have been assigned"))
            return Optional.of("Control flow was restructured by the decompiler. Initialise the variable where it is declared.");
        if (m.contains("unreachable statement") || m.contains("missing return statement"))
            return Optional.of("Control flow was restructured by the decompiler. Check the loop/branch structure against the bytecode.");
        if (m.contains("is not abstract and does not override abstract method") || m.contains("name clash"))
            return Optional.of("Often a bridge method or generic signature the decompiler could not reproduce. Compare with the original class's methods.");
        if (m.contains("cannot access") || m.contains("class file for") && m.contains("not found"))
            return Optional.of("A required library is missing or incomplete on the classpath. Check the Dependencies tab.");
        if (m.contains("does not exist") && m.contains("package"))
            return Optional.of("The library for this package is not on the classpath. See Missing packages below.");
        return Optional.empty();
    }
}

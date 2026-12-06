package com.zolkric.jarreconstructor.validation.diagnostics;

import com.zolkric.jarreconstructor.dependency.analyzer.KnownLibraries;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns Maven/javac output into structured diagnostics, unresolved symbols and dependency-resolution errors. */
public final class CompilerDiagnosticsParser {
    public record Diagnostic(String file, int line, int column, String message) {}

    public record Result(List<Diagnostic> errors, Set<String> unresolvedSymbols, Set<String> missingPackages,
                         List<String> resolutionErrors, Set<String> failedFiles) {
        public boolean hasCompilerErrors() { return !errors.isEmpty(); }
    }

    private static final Pattern ERROR = Pattern.compile("^\\[ERROR]\\s+(.+?\\.java):\\[(\\d+),(\\d+)]\\s+(.*)$");
    private static final Pattern SYMBOL = Pattern.compile("^\\[ERROR]\\s+symbol:\\s+(.*)$");
    private static final Pattern PKG_MISSING = Pattern.compile("package ([\\w.]+) does not exist");
    private static final List<String> RESOLUTION = List.of("Could not resolve dependencies", "Could not transfer artifact",
            "Failed to read artifact descriptor", "could not be resolved", "in offline mode", "Non-resolvable parent POM",
            "Plugin org.apache.maven.plugins");

    private CompilerDiagnosticsParser() {}

    public static Result parse(List<String> lines) {
        List<Diagnostic> errors = new ArrayList<>();
        Set<String> symbols = new TreeSet<>();
        Set<String> packages = new TreeSet<>();
        List<String> resolution = new ArrayList<>();
        Set<String> files = new TreeSet<>();
        Set<String> seen = new HashSet<>();   // Maven repeats every error in its final summary
        Diagnostic last = null;
        for (String raw : lines) {
            String line = raw.trim().startsWith("[ERROR]") ? raw.trim() : raw;
            Matcher m = ERROR.matcher(line);
            if (m.matches()) {
                String rel = relative(m.group(1));
                last = new Diagnostic(rel, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), m.group(4));
                if (seen.add(rel + ":" + last.line() + ":" + last.column() + ":" + last.message())) errors.add(last);
                files.add(rel);
                Matcher pk = PKG_MISSING.matcher(m.group(4));
                if (pk.find()) packages.add(pk.group(1));
                continue;
            }
            Matcher s = SYMBOL.matcher(line);
            if (s.matches() && last != null) { symbols.add(s.group(1).trim()); continue; }
            for (String marker : RESOLUTION) {
                if (line.contains(marker) && line.startsWith("[ERROR]")) {
                    if (resolution.size() < 20) resolution.add(line.length() > 600 ? line.substring(0, 600) : line);
                    break;
                }
            }
        }
        return new Result(errors, symbols, packages, resolution, files);
    }

    /** Suggests artifacts for missing packages using the known-library table. */
    public static Map<String, String> suggest(Set<String> missingPackages, KnownLibraries known) {
        Map<String, String> out = new TreeMap<>();
        for (String p : missingPackages) {
            String internal = p.replace('.', '/') + "/X";
            out.put(p, known.match(internal).map(e -> e.groupId() + (e.artifactId() == null ? ":(artifact unknown)" : ":" + e.artifactId()))
                    .orElse("no known artifact"));
        }
        return out;
    }

    static String relative(String path) {
        String p = path.replace('\\', '/');
        int i = p.indexOf("src/main/java/");
        return i >= 0 ? p.substring(i + "src/main/java/".length()) : p;
    }

    /**
     * A dependency error means a library is missing, which no other decompiler can fix. "cannot find symbol" is NOT treated as a
     * dependency error by itself: with all bundled jars on the classpath it usually means the decompiler produced a wrong member.
     */
    public static boolean isDependencyError(String message) {
        return message != null && ((message.contains("package ") && message.contains("does not exist"))
                || message.contains("cannot access") || message.contains("is not visible"));
    }

    /** Files whose errors are all code errors: candidates for another decompiler. Files with any dependency error are excluded. */
    public static Set<String> codeErrorFiles(Result r) {
        Set<String> withCode = new TreeSet<>();
        Set<String> withDependency = new HashSet<>();
        for (Diagnostic d : r.errors()) {
            if (isDependencyError(d.message())) withDependency.add(d.file());
            else withCode.add(d.file());
        }
        withCode.removeAll(withDependency);
        return withCode;
    }
}

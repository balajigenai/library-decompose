package com.zolkric.jarreconstructor.validation.diagnostics;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Decides whether a generated .java file is usable. An exit code or the mere existence of a file is not enough:
 * file present, non-empty, package matches its location, declaration present, no decompiler failure markers.
 */
@Component
public class SourceValidator {
    public static final String SUCCESS = "SUCCESS", PARTIAL = "PARTIAL", FAILED = "FAILED", MISSING = "MISSING";

    public record Check(String status, List<String> issues) {}

    private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");
    private static final long MAX_READ = 30_000_000L;

    private static final List<String> FAILED_MARKERS = List.of("Exception performing whole class analysis", "Decompilation failed");
    private static final List<String> PARTIAL_MARKERS = List.of("Couldn't be decompiled", "couldn't be decompiled",
            "Unable to fully structure code", "Exception decompiling", "Unable to decompile", "failed to decompile",
            "Could not load the following classes", "$VF: Unable");

    public Check check(Path file, String expectedPackage, String simpleName) {
        List<String> issues = new ArrayList<>();
        if (file == null || !Files.isRegularFile(file)) return new Check(MISSING, List.of("no source file generated"));
        String text;
        try {
            if (Files.size(file) == 0) return new Check(FAILED, List.of("source file is empty"));
            if (Files.size(file) > MAX_READ) return new Check(PARTIAL, List.of("source file too large to validate"));
            text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return new Check(FAILED, List.of("unreadable: " + e.getMessage()));
        }
        boolean failed = false;
        boolean partial = false;

        Matcher pm = PACKAGE.matcher(text);
        String actualPackage = pm.find() ? pm.group(1) : "";
        if (!actualPackage.equals(expectedPackage == null ? "" : expectedPackage)) {
            issues.add("package declaration '" + actualPackage + "' does not match expected '" + expectedPackage + "'");
            failed = true;
        }
        if (!"package-info".equals(simpleName)) {
            String q = Pattern.quote(simpleName);
            boolean decl = Pattern.compile("\\b(class|interface|enum|record)\\s+" + q + "\\b").matcher(text).find()
                    || Pattern.compile("@interface\\s+" + q + "\\b").matcher(text).find();
            if (!decl) { issues.add("no declaration of " + simpleName + " found"); failed = true; }
        }
        for (String m : FAILED_MARKERS) if (text.contains(m)) { issues.add("decompiler reported: " + m); failed = true; }
        for (String m : PARTIAL_MARKERS) if (text.contains(m)) { issues.add("decompiler marker: " + m); partial = true; break; }

        return new Check(failed ? FAILED : partial ? PARTIAL : SUCCESS, issues);
    }

    /** Case-insensitive path collisions (A.java vs a.java) break on case-insensitive file systems. */
    public List<String> findDuplicates(Collection<String> relativePaths) {
        Map<String, String> seen = new HashMap<>();
        List<String> dups = new ArrayList<>();
        for (String p : relativePaths) {
            String prev = seen.putIfAbsent(p.toLowerCase(Locale.ROOT), p);
            if (prev != null) dups.add(prev + " <-> " + p);
        }
        return dups;
    }
}

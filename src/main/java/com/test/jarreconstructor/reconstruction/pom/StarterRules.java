package com.test.jarreconstructor.reconstruction.pom;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Which libraries a Spring Boot starter (or a library such as the Prometheus registry) brings with it. The table is kept
 * by hand in {@code tidy-starters.csv}. It is the main source of error in the tidy pom, so the pom says it must be
 * verified, and any artifact the table does not name is simply kept in the tidy pom.
 *
 * <p>Format: {@code kind|emits|requires} starts a rule, lines starting with {@code +} add covered artifacts. Lists use ';'.
 * Kinds: BASE (coverage shared by every starter, never written), STARTER (written, also brings the base),
 * LIBRARY (written, no base). An artifact is {@code groupId:artifactId}.
 */
public final class StarterRules {
    public enum Kind { BASE, STARTER, LIBRARY }

    public record Rule(Kind kind, String emits, List<String> requires, List<String> covers) {}

    private final List<Rule> rules;

    private StarterRules(List<Rule> rules) { this.rules = List.copyOf(rules); }

    public List<Rule> rules() { return rules; }

    public boolean isEmpty() { return rules.isEmpty(); }

    public Optional<Rule> base() { return rules.stream().filter(r -> r.kind() == Kind.BASE).findFirst(); }

    public static StarterRules none() { return new StarterRules(List.of()); }

    /** The table shipped with the platform. */
    public static StarterRules defaults() {
        try (InputStream in = StarterRules.class.getResourceAsStream("/tidy-starters.csv")) {
            if (in == null) return none();
            return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read tidy-starters.csv", e);
        }
    }

    /** Parses the table; throws IllegalArgumentException for a malformed line so a bad edit is caught by the tests. */
    public static StarterRules parse(String text) {
        List<Rule> out = new ArrayList<>();
        Kind kind = null; String emits = null; List<String> requires = null; List<String> covers = null;
        int n = 0;
        for (String raw : text.split("\\R")) {
            n++;
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.startsWith("+")) {
                if (covers == null) throw new IllegalArgumentException("Line " + n + ": '+' before any rule");
                covers.addAll(list(line.substring(1), n));
                continue;
            }
            if (kind != null) out.add(new Rule(kind, emits, requires, List.copyOf(covers)));
            String[] p = line.split("\\|", -1);
            if (p.length != 3) throw new IllegalArgumentException("Line " + n + ": expected kind|emits|requires");
            try { kind = Kind.valueOf(p[0].trim().toUpperCase()); }
            catch (IllegalArgumentException e) { throw new IllegalArgumentException("Line " + n + ": unknown kind " + p[0].trim()); }
            emits = p[1].trim();
            check(emits, n);
            requires = list(p[2], n);
            if (requires.isEmpty()) throw new IllegalArgumentException("Line " + n + ": requires is empty");
            covers = new ArrayList<>();
        }
        if (kind != null) out.add(new Rule(kind, emits, requires, List.copyOf(covers)));
        return new StarterRules(out);
    }

    private static List<String> list(String s, int line) {
        List<String> out = new ArrayList<>();
        for (String x : s.split(";")) {
            String t = x.trim();
            if (t.isEmpty()) continue;
            check(t, line);
            out.add(t);
        }
        return out;
    }

    private static void check(String ga, int line) {
        String[] p = ga.split(":", -1);
        if (p.length != 2 || p[0].isBlank() || p[1].isBlank() || ga.chars().anyMatch(Character::isWhitespace))
            throw new IllegalArgumentException("Line " + line + ": not groupId:artifactId: " + ga);
    }

    @Override public String toString() { return Arrays.toString(rules.toArray()); }
}

package com.zolkric.jarreconstructor.validation.repair;

import com.zolkric.jarreconstructor.validation.diagnostics.CompilerDiagnosticsParser.Diagnostic;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Small, conservative source rewrites for compile errors that decompilers typically cause by losing generic type arguments.
 * Each rule works on one line, names the exact error it answers, and changes nothing when the line does not look as expected.
 * No rewrite is trusted by itself: the caller keeps it only if the rebuilt project has fewer errors (see SourceFixService).
 * Pure text logic, no parser, no network.
 */
public final class SourceFixers {
    private SourceFixers() {}

    public record Fix(String rule, int line, String before, String after) {}
    public record Result(String source, List<Fix> fixes) { public boolean changed() { return !fixes.isEmpty(); } }

    private static final Pattern OBJECT_TO = Pattern.compile("incompatible types: (?:java\\.lang\\.)?Object cannot be converted to (.+)$");
    private static final Pattern FOREACH = Pattern.compile(
            "\\bfor\\s*\\(\\s*(?:final\\s+)?(?<type>[A-Za-z_][\\w.]*(?:<[^()]*>)?(?:\\[\\])*)\\s+\\w+\\s*:");
    private static final Pattern DECL = Pattern.compile(
            "^(?<indent>\\s*)(?:final\\s+)?(?<type>[A-Za-z_][\\w.]*(?:<[^=;()]*>)?(?:\\[\\])*)\\s+\\w+\\s*=\\s*(?<expr>[^;]+?)\\s*;\\s*(?://.*)?$");
    private static final Pattern RETURN = Pattern.compile("^(?<indent>\\s*)return\\s+(?<expr>[^;]+?)\\s*;\\s*(?://.*)?$");
    private static final Pattern EMPTY_FACTORY = Pattern.compile(
            "\\b(?<q>(?:java\\.util\\.)?(?:List|Set))\\.of\\(\\s*\\)|\\b(?<c>(?:java\\.util\\.)?Collections)\\.(?<m>emptyList|emptySet)\\(\\s*\\)");
    private static final Set<String> PRIMITIVES = Set.of("int", "long", "short", "byte", "char", "boolean", "float", "double", "void", "var");

    public static Result apply(String source, List<Diagnostic> errors) {
        String[] lines = source.split("\n", -1);
        List<Fix> fixes = new ArrayList<>();
        Set<Integer> done = new HashSet<>();
        List<Diagnostic> ordered = new ArrayList<>(errors);
        ordered.sort(Comparator.comparingInt(Diagnostic::line).thenComparingInt(Diagnostic::column));
        for (Diagnostic d : ordered) {
            if (d.line() < 1 || d.line() > lines.length || !done.add(d.line())) continue;
            Matcher m = OBJECT_TO.matcher(d.message() == null ? "" : d.message().trim());
            if (!m.find()) { done.remove(d.line()); continue; }
            String target = m.group(1).trim();
            String line = lines[d.line() - 1];
            String fixed = typedEmptyFactory(line, target);
            String rule = "typed-empty-collection";
            if (fixed == null) { fixed = castDeclaration(line, target); rule = "cast-to-declared-type"; }
            if (fixed == null) { fixed = castReturn(line, target); rule = "cast-return-value"; }
            if (fixed == null || fixed.equals(line)) { done.remove(d.line()); continue; }
            lines[d.line() - 1] = fixed;
            fixes.add(new Fix(rule, d.line(), line.trim(), fixed.trim()));
        }
        return new Result(String.join("\n", lines), fixes);
    }

    /** {@code for (Foo f : cond ? a : List.of())}: javac infers List<Object>; the loop variable's type says what the element type is. */
    static String typedEmptyFactory(String line, String target) {
        Matcher f = FOREACH.matcher(line);
        if (!f.find()) return null;
        String type = f.group("type");
        if (!sameType(type, target) || PRIMITIVES.contains(type) || type.endsWith("]")) return null;
        String head = line.substring(0, f.end()), rest = line.substring(f.end());
        Matcher e = EMPTY_FACTORY.matcher(rest);
        StringBuilder sb = new StringBuilder();
        boolean any = false;
        while (e.find()) {
            any = true;
            String repl = e.group("q") != null ? e.group("q") + ".<" + type + ">of()" : e.group("c") + ".<" + type + ">" + e.group("m") + "()";
            e.appendReplacement(sb, Matcher.quoteReplacement(repl));
        }
        if (!any) return null;
        e.appendTail(sb);
        return head + sb;
    }

    /** {@code Foo x = expr;} where javac sees Object: the declared type is what the bytecode checked, so cast to it. */
    static String castDeclaration(String line, String target) {
        Matcher d = DECL.matcher(line);
        if (!d.matches()) return null;
        String type = d.group("type");
        if (!sameType(type, target) || PRIMITIVES.contains(type) || type.startsWith("return") || type.equals("new")) return null;
        String expr = d.group("expr");
        if (expr.startsWith("(" + type + ")") || expr.startsWith("new ")) return null;
        return line.substring(0, d.start("expr")) + "(" + type + ") (" + expr + ")" + line.substring(d.end("expr"));
    }

    /** {@code return expr;} where javac sees Object: cast to the type javac names, when that is a plain (non-generic) type. */
    static String castReturn(String line, String target) {
        if (!target.matches("[A-Za-z_][\\w.$]*") || PRIMITIVES.contains(target)) return null;
        Matcher r = RETURN.matcher(line);
        if (!r.matches()) return null;
        String expr = r.group("expr");
        if (expr.startsWith("(" + target + ")") || expr.startsWith("new ")) return null;
        return line.substring(0, r.start("expr")) + "(" + target + ") (" + expr + ")" + line.substring(r.end("expr"));
    }

    /** The source spells the type as written ("Filter" or "Outer.Filter"), javac prints it qualified: compare the last name. */
    static boolean sameType(String written, String fromJavac) {
        return lastName(written).equals(lastName(fromJavac));
    }

    static String lastName(String t) {
        String s = t.replaceAll("<.*>", "").replace("[]", "").trim();
        return s.substring(s.lastIndexOf('.') + 1);
    }
}

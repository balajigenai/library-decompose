package com.test.jarreconstructor.validation.equivalence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.test.jarreconstructor.validation.equivalence.BytecodeEquivalence;
import com.test.jarreconstructor.validation.equivalence.BytecodeEquivalence.ClassScore;
import com.test.jarreconstructor.validation.equivalence.BytecodeEquivalence.Result;

class BytecodeEquivalenceTest {
    @TempDir Path tmp;

    /** Compiles one source file into a fresh directory and returns it. */
    private Path compile(String label, String className, String source) throws IOException {
        Path src = tmp.resolve(label + "-src"), out = tmp.resolve(label + "-out");
        Files.createDirectories(src); Files.createDirectories(out);
        Files.writeString(src.resolve(className + ".java"), source);
        JavaCompiler c = ToolProvider.getSystemJavaCompiler();
        int rc = c.run(null, null, null, "-nowarn", "-d", out.toString(), src.resolve(className + ".java").toString());
        assertEquals(0, rc);
        return out;
    }

    private static Map<String, Path> classes(Path dir) throws IOException {
        Map<String, Path> m = new LinkedHashMap<>();
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path p : (Iterable<Path>) s.filter(x -> x.toString().endsWith(".class"))::iterator) {
                String n = dir.relativize(p).toString().replace('\\', '/');
                m.put(n.substring(0, n.length() - 6), p);
            }
        }
        return m;
    }

    private static final String BASE = "package p; import java.util.*; public class A {\n"
            + " private final List<String> names = new ArrayList<>();\n"
            + " public int count(String s) { int n = 0; for (String x : names) { if (x.equals(s)) n++; } return n; }\n"
            + " public void add(String s) { if (s == null) throw new IllegalArgumentException(\"null\"); names.add(s); }\n"
            + " public Runnable job() { return new Runnable() { public void run() { System.out.println(\"one\"); } }; }\n"
            + " public Runnable other() { return new Runnable() { public void run() { System.out.println(\"two\"); } }; }\n"
            + " public Comparator<String> cmp() { return (a, b) -> a.length() - b.length(); }\n"
            + "}\n";

    private ClassScore score(Result r, String name) {
        return r.classes().stream().filter(c -> c.className().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void identicalSourcesScoreOne() throws IOException {
        Path a = compile("a", "A", BASE), b = compile("b", "A", BASE);
        Result r = BytecodeEquivalence.compare(classes(a), b);
        assertEquals("IDENTICAL", score(r, "p.A").status());
        assertEquals(1.0, r.summary().averageScore());
        assertEquals(0, r.summary().missing());
    }

    @Test
    void swappedAnonymousClassesAreStillIdentical() throws IOException {
        // javac numbers anonymous classes by source order; a decompiler may emit them in another order
        String swapped = BASE.replace("\"one\"", "\"TMP\"").replace("\"two\"", "\"one\"").replace("\"TMP\"", "\"two\"");
        Path a = compile("a", "A", BASE), b = compile("b", "A", swapped);
        Result r = BytecodeEquivalence.compare(classes(a), b);
        assertEquals("IDENTICAL", score(r, "p.A").status());
    }

    @Test
    void differentCallsInsteadOfIteratorScoreBelowOneButStayComparable() throws IOException {
        String indexed = BASE.replace(" public int count(String s) { int n = 0; for (String x : names) { if (x.equals(s)) n++; } return n; }\n",
                " public int count(String s) { int n = 0; for (int i = 0; i < names.size(); i++) { if (names.get(i).equals(s)) n++; } return n; }\n");
        Path a = compile("a", "A", BASE), b = compile("b", "A", indexed);
        ClassScore c = score(BytecodeEquivalence.compare(classes(a), b), "p.A");
        assertTrue(c.score() < 1.0);
        assertTrue(c.score() > 0.7);
    }

    @Test
    void changedBehaviourScoresLowerAndNamesTheMethod() throws IOException {
        String changed = BASE.replace("names.add(s);", "names.add(s.toUpperCase()); names.add(s.trim());")
                .replace("if (x.equals(s)) n++;", "if (x.equalsIgnoreCase(s)) n += 2;");
        Path a = compile("a", "A", BASE), b = compile("b", "A", changed);
        Result r = BytecodeEquivalence.compare(classes(a), b);
        ClassScore c = score(r, "p.A");
        assertTrue(c.score() < 0.97);
        assertTrue(c.weakMethods().stream().anyMatch(m -> m.method().startsWith("count(")));
    }

    @Test
    void missingMethodShowsInStructure() throws IOException {
        String fewer = BASE.replace(" public void add(String s) { if (s == null) throw new IllegalArgumentException(\"null\"); names.add(s); }\n", "");
        Path a = compile("a", "A", BASE), b = compile("b", "A", fewer);
        ClassScore c = score(BytecodeEquivalence.compare(classes(a), b), "p.A");
        assertTrue(c.missingMembers().stream().anyMatch(m -> m.startsWith("method:add(")));
        assertTrue(c.score() < 1.0);
    }

    @Test
    void classAbsentFromRebuiltIsMissing() throws IOException {
        Path a = compile("a", "A", BASE);
        Path empty = tmp.resolve("empty"); Files.createDirectories(empty);
        Result r = BytecodeEquivalence.compare(classes(a), empty);
        assertEquals("MISSING", score(r, "p.A").status());
        assertEquals(1, r.summary().missing());
        assertEquals(0.0, r.summary().averageScore());
    }

    @Test
    void anonymousClassNamesAreFoldedIntoTheirHost() {
        assertEquals("p/A", BytecodeEquivalence.unitOf("p/A$1"));
        assertEquals("p/A", BytecodeEquivalence.unitOf("p/A$12$3"));
        assertEquals("p/A$Inner", BytecodeEquivalence.unitOf("p/A$Inner"));
        assertEquals("p/A$Inner", BytecodeEquivalence.unitOf("p/A$Inner$1"));
    }
}

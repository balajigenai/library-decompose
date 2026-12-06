package com.test.jarreconstructor.rename;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import com.test.jarreconstructor.rename.RenamePlanner.*;

class RenamePlannerTest {
    private static final String J = "src/main/java/", R = "src/main/resources/";

    private static Map<String, byte[]> project() {
        Map<String, byte[]> m = new LinkedHashMap<>();
        put(m, J + "com/old/Foo.java", "package com.old;\n\npublic class Foo {\n  public Foo() {}\n  String n = \"Foo\"; // Foo\n}\n");
        put(m, J + "com/old/Bar.java", "package com.old;\nclass Bar { Foo f = new Foo(); }\n");
        put(m, J + "com/old/sub/Baz.java", "package com.old.sub;\nimport com.old.Foo;\nimport com.old.*;\nclass Baz { Foo f; String c = \"com.old.Foo\"; }\n");
        put(m, J + "com/other/Qux.java", "package com.other;\nclass Qux { Foo mine; com.old.Foo theirs; }\n");
        put(m, J + "com/old/Svc.java", "package com.old;\n@Service\npublic class Svc {}\n");
        put(m, R + "META-INF/spring.factories", "x=com.old.Foo,com.old.Bar\n");
        put(m, R + "com/old/map.xml", "<m type=\"com.old.Foo\"/>");
        m.put(R + "logo.png", new byte[]{1, 2, 3});
        return m;
    }

    private static void put(Map<String, byte[]> m, String k, String v) { m.put(k, v.getBytes(StandardCharsets.UTF_8)); }
    private static String get(Plan p, String k) { byte[] b = p.files().get(k); return b == null ? null : new String(b, StandardCharsets.UTF_8); }

    @Test void packageRenameMovesFilesAndRewritesReferences() {
        Plan p = RenamePlanner.plan(project(), new Mapping(List.of(new PackageRename("com.old", "org.neu")), List.of()));
        assertTrue(p.ok(), p.conflicts().toString());
        assertTrue(get(p, J + "org/neu/Foo.java").startsWith("package org.neu;"));
        assertTrue(get(p, J + "org/neu/sub/Baz.java").contains("import org.neu.Foo;"));
        assertTrue(get(p, J + "org/neu/sub/Baz.java").contains("\"org.neu.Foo\""));
        assertNull(get(p, J + "com/old/Foo.java"));
        assertEquals("x=org.neu.Foo,org.neu.Bar\n", get(p, R + "META-INF/spring.factories"));
        assertTrue(get(p, R + "org/neu/map.xml").contains("org.neu.Foo"));
        assertEquals(3, p.files().get(R + "logo.png").length);
        assertTrue(p.moves().contains(new Move(J + "com/old/Foo.java", J + "org/neu/Foo.java")));
    }

    @Test void packageNameDoesNotMatchLongerPrefix() {
        Map<String, byte[]> m = new LinkedHashMap<>();
        put(m, J + "com/older/A.java", "package com.older;\nclass A { String s = \"com.older.X\"; }\n");
        put(m, J + "com/old/B.java", "package com.old;\nclass B {}\n");
        Plan p = RenamePlanner.plan(m, new Mapping(List.of(new PackageRename("com.old", "com.neu")), List.of()));
        assertTrue(get(p, J + "com/older/A.java").contains("package com.older;"));
        assertTrue(get(p, J + "com/neu/B.java").contains("package com.neu;"));
    }

    @Test void classRenameOnlyWhereNameCertainlyMeansTheClass() {
        Plan p = RenamePlanner.plan(project(), new Mapping(List.of(), List.of(new ClassRename("com.old.Foo", "Widget"))));
        assertTrue(p.ok(), p.conflicts().toString());
        String foo = get(p, J + "com/old/Widget.java");
        assertTrue(foo.contains("public class Widget"));
        assertTrue(foo.contains("public Widget()"));
        assertTrue(foo.contains("\"Foo\" ; // Foo".replace(" ;", ";")) || foo.contains("\"Foo\"; // Foo"));
        assertTrue(get(p, J + "com/old/Bar.java").contains("Widget f = new Widget();"));
        assertTrue(get(p, J + "com/old/sub/Baz.java").contains("import com.old.Widget;"));
        assertTrue(get(p, J + "com/old/sub/Baz.java").contains("\"com.old.Widget\""));
        // Qux has neither import nor same package: only the qualified name is changed
        assertEquals("package com.other;\nclass Qux { Foo mine; com.old.Widget theirs; }\n", get(p, J + "com/other/Qux.java"));
        assertEquals("x=com.old.Widget,com.old.Bar\n", get(p, R + "META-INF/spring.factories"));
        assertTrue(p.warnings().stream().anyMatch(w -> w.contains("Foo.java") || w.contains("Widget.java")));
    }

    @Test void springBeanNameWarning() {
        Plan p = RenamePlanner.plan(project(), new Mapping(List.of(), List.of(new ClassRename("com.old.Svc", "Worker"))));
        assertTrue(p.warnings().stream().anyMatch(w -> w.contains("bean name changes from 'svc' to 'worker'")), p.warnings().toString());
    }

    @Test void conflictsStopThePlan() {
        Plan exists = RenamePlanner.plan(project(), new Mapping(List.of(), List.of(new ClassRename("com.old.Foo", "Bar"))));
        assertFalse(exists.ok());
        Plan missing = RenamePlanner.plan(project(), new Mapping(List.of(), List.of(new ClassRename("com.old.Nope", "X"))));
        assertFalse(missing.ok());
        Plan badName = RenamePlanner.plan(project(), new Mapping(List.of(new PackageRename("com.old", "org.1bad")), List.of()));
        assertFalse(badName.ok());
        Plan empty = RenamePlanner.plan(project(), new Mapping(List.of(), List.of()));
        assertFalse(empty.ok());
        Plan swap = RenamePlanner.plan(project(), new Mapping(List.of(), List.of(new ClassRename("com.old.Foo", "Bar"), new ClassRename("com.old.Bar", "Foo"))));
        assertFalse(swap.ok());
    }

    @Test void packageAndClassTogetherAndWrappedZipRoot() {
        Map<String, byte[]> m = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> e : project().entrySet()) m.put("proj/" + e.getKey(), e.getValue());
        Plan p = RenamePlanner.plan(m, new Mapping(List.of(new PackageRename("com.old", "org.neu")), List.of(new ClassRename("com.old.Foo", "Widget"))));
        assertTrue(p.ok(), p.conflicts().toString());
        assertTrue(get(p, "proj/" + J + "org/neu/Widget.java").contains("package org.neu;"));
        assertTrue(get(p, "proj/" + J + "org/neu/Bar.java").contains("Widget f = new Widget();"));
        assertEquals("x=org.neu.Widget,org.neu.Bar\n", get(p, "proj/" + R + "META-INF/spring.factories"));
    }

    @Test void maskHidesStringsAndComments() {
        String s = "a \"x // y\" /* b */ c // d\n'e'";
        String m = RenamePlanner.mask(s);
        assertEquals(s.length(), m.length());
        assertEquals("a", m.substring(0, 1));
        assertTrue(m.contains("c"));
        assertFalse(m.contains("x") || m.contains("b") || m.contains("d") || m.contains("e"));
    }

    @Test void bothPomsAreTreatedAsTextSoTheMainClassFollowsARename() {
        assertTrue(RenamePlanner.isText("pom.xml"));
        assertTrue(RenamePlanner.isText("pom-tidy.xml"));
        assertTrue(RenamePlanner.isText("some/folder/pom-tidy.xml"));
        assertFalse(RenamePlanner.isText("pom-tidy.bak"));
    }

    @Test void packageThatMatchesNothingStopsThePlan() {
        Plan p = RenamePlanner.plan(project(), new Mapping(List.of(new PackageRename("com.typo", "org.neu")), List.of()));
        assertFalse(p.ok());
        assertTrue(p.conflicts().stream().anyMatch(c -> c.contains("Package not found in this project: com.typo")), p.conflicts().toString());
    }

    @Test void retraceListsEveryChangedClassAndPackage() {
        Plan p = RenamePlanner.plan(project(), new Mapping(List.of(new PackageRename("com.old", "org.neu")), List.of(new ClassRename("com.old.Foo", "Widget"))));
        assertTrue(p.ok(), p.conflicts().toString());
        assertTrue(p.retrace().contains("com.old.Foo -> org.neu.Widget"), p.retrace().toString());
        assertTrue(p.retrace().contains("com.old.Bar -> org.neu.Bar"), p.retrace().toString());
        assertTrue(p.retrace().contains("com.old.sub.Baz -> org.neu.sub.Baz"), p.retrace().toString());
        assertTrue(p.packages().contains("com.old -> org.neu"), p.packages().toString());
        assertTrue(p.packages().contains("com.old.sub -> org.neu.sub"), p.packages().toString());
    }

    @Test void caseOnlyCollisionIsAConflict() {
        Map<String, byte[]> m = new LinkedHashMap<>();
        put(m, J + "com/old/Foo.java", "package com.old;\nclass Foo {}\n");
        put(m, J + "com/old/Bar.java", "package com.old;\nclass Bar {}\n");
        Plan p = RenamePlanner.plan(m, new Mapping(List.of(), List.of(new ClassRename("com.old.Foo", "bar"))));
        assertFalse(p.ok());
        assertTrue(p.conflicts().stream().anyMatch(c -> c.contains("letter case")), p.conflicts().toString());
    }

    @Test void serializableAndJpaEntityWarnings() {
        Map<String, byte[]> m = new LinkedHashMap<>();
        put(m, J + "com/old/Cart.java", "package com.old;\nimport java.io.Serializable;\nclass Cart implements Serializable {}\n");
        put(m, J + "com/old/User.java", "package com.old;\n@Entity\nclass User {}\n");
        Plan p = RenamePlanner.plan(m, new Mapping(List.of(new PackageRename("com.old", "com.neu")), List.of(new ClassRename("com.old.User", "Account"))));
        assertTrue(p.ok(), p.conflicts().toString());
        assertTrue(p.warnings().stream().anyMatch(w -> w.contains("implement Serializable")), p.warnings().toString());
        assertTrue(p.warnings().stream().anyMatch(w -> w.contains("JPA entity without @Table")), p.warnings().toString());
    }

    @Test void qualifiedNewClassNameGetsAClearMessage() {
        Plan p = RenamePlanner.plan(project(), new Mapping(List.of(), List.of(new ClassRename("com.old.Foo", "com.neu.Widget"))));
        assertFalse(p.ok());
        assertTrue(p.conflicts().stream().anyMatch(c -> c.contains("simple name only") && c.contains("Widget")), p.conflicts().toString());
    }

    @Test void checkValidatesAMappingWithoutAProject() {
        assertTrue(RenamePlanner.check(new Mapping(List.of(new PackageRename("com.old", "com.neu")), List.of())).isEmpty());
        assertFalse(RenamePlanner.check(new Mapping(List.of(), List.of())).isEmpty());
        assertFalse(RenamePlanner.check(new Mapping(List.of(new PackageRename("com.old", "1bad")), List.of())).isEmpty());
    }
}

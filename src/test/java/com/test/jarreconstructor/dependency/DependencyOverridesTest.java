package com.test.jarreconstructor.dependency;

import static com.test.jarreconstructor.dependency.model.DependencyOverrides.*;
import static org.junit.jupiter.api.Assertions.*;

import com.test.jarreconstructor.dependency.model.DependencyOverrides;
import com.test.jarreconstructor.dependency.model.DependencyOverrides.Override;
import com.test.jarreconstructor.dependency.model.DependencyRecord;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DependencyOverridesTest {
    private static DependencyRecord dep(String g, String a, String v, String type) {
        return new DependencyRecord(g, a, v, type, "FILE_NAME", "PROBABLE", "UNRESOLVED_COORDINATES", "evidence", "compile");
    }

    private static Override pin(String g, String a, String v) { return new Override("PIN", g, a, v, null, null); }
    private static Override exclude(String g, String a) { return new Override("EXCLUDE", g, a, null, null, null); }

    private final List<DependencyRecord> base = List.of(
            dep("com.google.guava", "guava", "31.0", "EXTERNAL"),
            dep(null, "mystery", null, "EXTERNAL"),
            dep("javax", "jdk-thing", null, "JDK"),
            dep("org.acme", "bundled", "1.0", "NESTED"));

    @Test void pinReplacesEntryWithSameCoordinatesAndKeepsType() {
        List<DependencyRecord> out = apply(base, List.of(pin("org.acme", "bundled", "2.0")));
        assertEquals(4, out.size());
        DependencyRecord d = out.get(3);
        assertEquals("2.0", d.version());
        assertEquals("NESTED", d.type());
        assertEquals(METHOD, d.method());
        assertEquals("CONFIRMED", d.confidence());
        assertEquals("Set by the job owner", d.evidence());
    }

    @Test void pinCanReplaceAnEntryWithoutGroup() {
        Override o = new Override("PIN", "org.mystery", "mystery-lib", "1.2.3", null, "mystery");
        List<DependencyRecord> out = apply(base, List.of(o));
        assertEquals(4, out.size());
        assertEquals("org.mystery", out.get(1).groupId());
        assertEquals("mystery-lib", out.get(1).artifactId());
        assertEquals("1.2.3", out.get(1).version());
    }

    @Test void pinWithoutMatchIsAddedAsExternal() {
        List<DependencyRecord> out = apply(base, List.of(pin("org.new", "extra", "9")));
        assertEquals(5, out.size());
        assertEquals("EXTERNAL", out.get(4).type());
        assertEquals("compile", out.get(4).scope());
    }

    @Test void pinDoesNotLeaveTwoEntriesWithTheSameCoordinates() {
        List<DependencyRecord> in = new ArrayList<>(base);
        in.add(dep("org.acme", "dup", "1", "EXTERNAL"));
        Override o = new Override("PIN", "org.acme", "dup", "3", null, "mystery");
        List<DependencyRecord> out = apply(in, List.of(o));
        assertEquals(1, out.stream().filter(d -> "dup".equals(d.artifactId())).count());
        assertEquals("3", out.stream().filter(d -> "dup".equals(d.artifactId())).findFirst().get().version());
        assertTrue(out.stream().noneMatch(d -> "mystery".equals(d.artifactId())));
    }

    @Test void excludeRemovesMatchingEntriesOnly() {
        List<DependencyRecord> out = apply(base, List.of(exclude("com.google.guava", "guava"), exclude(null, "mystery")));
        assertEquals(2, out.size());
        assertEquals("jdk-thing", out.get(0).artifactId());
    }

    @Test void jdkEntriesAreNeverTouched() {
        List<DependencyRecord> out = apply(base, List.of(exclude("javax", "jdk-thing"), pin("javax", "jdk-thing", "1")));
        assertTrue(out.stream().anyMatch(d -> d.isJdk() && "jdk-thing".equals(d.artifactId())));
        assertEquals(1, out.stream().filter(d -> "jdk-thing".equals(d.artifactId())).filter(DependencyRecord::isJdk).count());
    }

    @Test void applyDoesNotChangeItsInput() {
        apply(base, List.of(exclude("com.google.guava", "guava")));
        assertEquals(4, base.size());
        assertEquals("31.0", base.get(0).version());
    }

    @Test void applyWithNothingReturnsACopy() {
        assertEquals(base, apply(base, null));
        assertEquals(base, apply(base, List.of()));
    }

    @Test void validListPasses() {
        assertNull(validate(List.of(pin("org.acme", "lib", "1.0.0-RC1+build"), exclude(null, "mystery")), Set.of()));
        assertNull(validate(List.of(), Set.of()));
    }

    @Test void actionIsCaseInsensitiveAndBlankValuesAreNull() {
        assertNull(validate(List.of(new Override("pin", " org.acme ", " lib ", " 1.0 ", " ", "")), Set.of()));
    }

    @Test void problemsNameTheCorrection() {
        assertTrue(validate(List.of(pin("org.acme", "lib", "1"), new Override("DROP", "a", "b", null, null, null)), Set.of()).startsWith("Correction 2:"));
        assertNotNull(validate(List.of(pin(null, "lib", "1")), Set.of()));
        assertNotNull(validate(List.of(pin("g", null, "1")), Set.of()));
        assertNotNull(validate(List.of(pin("g", "a", null)), Set.of()));
        assertNotNull(validate(List.of(pin("g/../x", "a", "1")), Set.of()));
        assertNotNull(validate(List.of(pin("g", "a b", "1")), Set.of()));
        assertNotNull(validate(List.of(pin("g", "a", "1<2")), Set.of()));
        assertNotNull(validate(List.of(pin("g", "a", "1\n2")), Set.of()));
        assertNotNull(validate(List.of(new Override("PIN", "g", "a", "1", "x y", null)), Set.of()));
        assertNotNull(validate(null, Set.of()));
        assertNotNull(validate(java.util.Arrays.asList((Override) null), Set.of()));
    }

    @Test void tooLongValuesAreRefused() {
        assertNotNull(validate(List.of(pin("g", "a".repeat(129), "1")), Set.of()));
        assertNotNull(validate(List.of(pin("g", "a", "1".repeat(65))), Set.of()));
    }

    @Test void duplicatesAreRefused() {
        assertTrue(validate(List.of(pin("g", "a", "1"), exclude("g", "a")), Set.of()).contains("twice"));
    }

    @Test void limitIsEnforced() {
        List<Override> many = new ArrayList<>();
        for (int i = 0; i <= MAX_ENTRIES; i++) many.add(pin("g", "a" + i, "1"));
        assertNotNull(validate(many, Set.of()));
        assertNull(validate(many.subList(0, MAX_ENTRIES), Set.of()));
    }

    @Test void jdkTargetsAreRefused() {
        assertTrue(validate(List.of(exclude("javax", "jdk-thing")), Set.of("javax:jdk-thing")).contains("JDK"));
        assertTrue(validate(List.of(new Override("PIN", "g", "a", "1", "javax", "jdk-thing")), Set.of("javax:jdk-thing")).contains("JDK"));
    }

    @Test void writeThenReadRoundTrips() throws Exception {
        Path dir = Files.createTempDirectory("overrides");
        List<Override> list = List.of(pin("org.acme", "lib", "1.0"), exclude(null, "mystery"));
        DependencyOverrides.write(dir, list);
        assertTrue(Files.isRegularFile(dir.resolve(FILE)));
        assertEquals(list, DependencyOverrides.read(dir));
        assertFalse(Files.exists(dir.resolve(FILE + ".tmp")));
    }

    @Test void writingAnEmptyListRemovesTheFile() throws Exception {
        Path dir = Files.createTempDirectory("overrides");
        DependencyOverrides.write(dir, List.of(pin("g", "a", "1")));
        DependencyOverrides.write(dir, List.of());
        assertFalse(Files.exists(dir.resolve(FILE)));
        assertEquals(List.of(), DependencyOverrides.read(dir));
    }

    @Test void missingFileMeansNoCorrections() throws Exception {
        assertEquals(List.of(), DependencyOverrides.read(Files.createTempDirectory("overrides")));
    }

    @Test void unreadableFileIsReportedNotIgnored() throws Exception {
        Path dir = Files.createTempDirectory("overrides");
        Files.writeString(dir.resolve(FILE), "{not json");
        assertThrows(java.io.IOException.class, () -> DependencyOverrides.read(dir));
    }

    @Test void unknownFieldsInTheFileAreIgnored() throws Exception {
        Path dir = Files.createTempDirectory("overrides");
        Files.writeString(dir.resolve(FILE), "[{\"action\":\"pin\",\"groupId\":\"g\",\"artifactId\":\"a\",\"version\":\"1\",\"extra\":true}]");
        assertEquals(List.of(pin("g", "a", "1")), DependencyOverrides.read(dir));
    }
}

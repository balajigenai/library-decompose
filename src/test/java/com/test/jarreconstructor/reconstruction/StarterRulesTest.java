package com.test.jarreconstructor.reconstruction;

import static org.junit.jupiter.api.Assertions.*;

import com.test.jarreconstructor.reconstruction.pom.StarterRules;
import com.test.jarreconstructor.reconstruction.pom.StarterRules.Kind;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StarterRulesTest {
    @Test void theShippedTableParsesAndIsConsistent() {
        StarterRules r = StarterRules.defaults();
        assertFalse(r.isEmpty());
        assertTrue(r.base().isPresent());
        Set<String> emits = new HashSet<>();
        for (StarterRules.Rule rule : r.rules()) {
            assertTrue(emits.add(rule.emits()), "duplicate rule " + rule.emits());
            assertFalse(rule.covers().isEmpty(), "no covers: " + rule.emits());
            if (rule.kind() == Kind.STARTER) assertTrue(rule.emits().startsWith("org.springframework.boot:spring-boot-starter-"), rule.emits());
            Set<String> own = new HashSet<>();
            for (String c : rule.covers()) assertTrue(own.add(c), "listed twice in " + rule.emits() + ": " + c);
        }
    }

    @Test void parsesRulesAndContinuationLines() {
        StarterRules r = StarterRules.parse("# c\nSTARTER|g:s|g:a;g:b\n+g:a;g:b\n+g:c\n\nLIBRARY|g:l|g:l\n+g:x\n");
        assertEquals(2, r.rules().size());
        assertEquals(java.util.List.of("g:a", "g:b", "g:c"), r.rules().get(0).covers());
        assertEquals(Kind.LIBRARY, r.rules().get(1).kind());
    }

    @Test void malformedLinesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> StarterRules.parse("+g:a\n"));
        assertThrows(IllegalArgumentException.class, () -> StarterRules.parse("STARTER|g:s\n"));
        assertThrows(IllegalArgumentException.class, () -> StarterRules.parse("WHAT|g:s|g:a\n"));
        assertThrows(IllegalArgumentException.class, () -> StarterRules.parse("STARTER|gs|g:a\n"));
        assertThrows(IllegalArgumentException.class, () -> StarterRules.parse("STARTER|g:s|\n"));
        assertThrows(IllegalArgumentException.class, () -> StarterRules.parse("STARTER|g:s|g:a\n+g:a b\n"));
    }

    @Test void emptyTextGivesNoRules() {
        assertTrue(StarterRules.parse("# only comments\n").isEmpty());
        assertTrue(StarterRules.none().isEmpty());
    }
}

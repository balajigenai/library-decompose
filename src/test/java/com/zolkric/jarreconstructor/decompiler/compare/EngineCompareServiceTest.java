package com.zolkric.jarreconstructor.decompiler.compare;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EngineCompareServiceTest {
    @Test
    void acceptsPlainClassPaths() {
        assertTrue(EngineCompareService.validHost("com/acme/Foo"));
        assertTrue(EngineCompareService.validHost("Foo"));
        assertTrue(EngineCompareService.validHost("com/acme/Foo$Inner"));
    }

    @Test
    void rejectsTraversalAndOddPaths() {
        for (String bad : new String[] {null, "", "../Foo", "com/../Foo", "/etc/passwd", "com\\acme\\Foo", "com//Foo", "C:/Foo", "a\0b", "./Foo"})
            assertFalse(EngineCompareService.validHost(bad));
    }
}

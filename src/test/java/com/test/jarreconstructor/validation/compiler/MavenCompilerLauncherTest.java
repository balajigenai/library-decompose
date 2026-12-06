package com.test.jarreconstructor.validation.compiler;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

import com.test.jarreconstructor.validation.compiler.MavenCompiler;

class MavenCompilerLauncherTest {
    @Test void windowsGoesThroughCmdUnlessExe() {
        String old = System.getProperty("os.name");
        try {
            System.setProperty("os.name", "Windows 11");
            assertEquals(List.of("cmd.exe", "/c", "mvn"), MavenCompiler.launcher("mvn"));
            assertEquals(List.of("cmd.exe", "/c", "C:\\maven\\bin\\mvn.cmd"), MavenCompiler.launcher("C:\\maven\\bin\\mvn.cmd"));
            assertEquals(List.of("C:\\tools\\mvn.exe"), MavenCompiler.launcher("C:\\tools\\mvn.exe"));
            System.setProperty("os.name", "Linux");
            assertEquals(List.of("mvn"), MavenCompiler.launcher("mvn"));
        } finally {
            System.setProperty("os.name", old);
        }
    }
}

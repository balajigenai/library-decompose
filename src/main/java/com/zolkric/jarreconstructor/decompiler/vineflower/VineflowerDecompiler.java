package com.zolkric.jarreconstructor.decompiler.vineflower;

import com.zolkric.jarreconstructor.configuration.JarReconProperties;
import com.zolkric.jarreconstructor.decompiler.api.DecompilationRequest;
import com.zolkric.jarreconstructor.decompiler.engine.ExternalJavaDecompiler;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class VineflowerDecompiler extends ExternalJavaDecompiler {
    public static final String NAME = "VINEFLOWER";

    public VineflowerDecompiler(JarReconProperties props) {
        super(NAME, props.decompiler().vineflowerJar(), "org.jetbrains.java.decompiler.main.decompiler.ConsoleDecompiler");
    }

    @Override protected boolean inputMustBeJar() { return false; }

    @Override
    protected List<String> command(Path jar, DecompilationRequest r, Path input, Path outDir) {
        List<String> c = new ArrayList<>(List.of(javaBin(), "-Xmx" + r.memoryMb() + "m", "-Djava.awt.headless=true",
                "-jar", jar.toString(), "-dgs=1", "-rsy=1", "-asc=1", "-log=WARN",
                "-thr=" + Math.min(4, Math.max(1, Runtime.getRuntime().availableProcessors()))));
        c.add("-e=" + r.classesDir());                       // whole class tree as context for subsets
        for (Path lib : r.libraries()) c.add("-e=" + lib);
        c.add(input.toString());
        c.add(outDir.toString());
        return c;
    }
}

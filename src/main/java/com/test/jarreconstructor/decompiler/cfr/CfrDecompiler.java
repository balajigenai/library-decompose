package com.test.jarreconstructor.decompiler.cfr;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

import com.test.jarreconstructor.configuration.JarReconProperties;
import com.test.jarreconstructor.decompiler.api.DecompilationRequest;
import com.test.jarreconstructor.decompiler.engine.ExternalJavaDecompiler;

@Component
public class CfrDecompiler extends ExternalJavaDecompiler {
    public static final String NAME = "CFR";

    public CfrDecompiler(JarReconProperties props) {
        super(NAME, props.decompiler().cfrJar(), "org.benf.cfr.reader.Main");
    }

    @Override protected boolean inputMustBeJar() { return true; }

    @Override
    protected List<String> command(Path jar, DecompilationRequest r, Path input, Path outDir) {
        List<Path> cp = new ArrayList<>();
        cp.add(r.classesDir());
        cp.addAll(r.libraries());
        String extra = cp.stream().map(Path::toString).collect(Collectors.joining(File.pathSeparator));
        return new ArrayList<>(List.of(javaBin(), "-Xmx" + r.memoryMb() + "m", "-Djava.awt.headless=true", "-jar", jar.toString(),
                input.toString(), "--outputdir", outDir.toString(), "--extraclasspath", extra, "--silent", "true"));
    }
}

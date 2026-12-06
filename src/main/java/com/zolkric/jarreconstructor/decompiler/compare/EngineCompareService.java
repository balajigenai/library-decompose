package com.zolkric.jarreconstructor.decompiler.compare;

import com.zolkric.jarreconstructor.decompiler.orchestrator.DecompilationOrchestrator;
import com.zolkric.jarreconstructor.storage.StorageService;
import com.zolkric.jarreconstructor.validation.diagnostics.SourceValidator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * Decompiles one class with a chosen engine on demand, so the person can compare it with the source the job shipped.
 * The class files stay in the job workspace; results are cached there under work/alt/. Strictly local.
 */
@Service
public class EngineCompareService {
    public static final Set<String> ENGINES = Set.of("VINEFLOWER", "CFR");
    /** Hard cap so a request cannot ask for an enormous file. */
    public static final long MAX_BYTES = 4L * 1024 * 1024;

    public record Alternate(String engine, String status, List<String> issues, String source) {}
    public static final class Unavailable extends RuntimeException { public Unavailable(String m) { super(m); } }
    public static final class TooLarge extends RuntimeException { public TooLarge(String m) { super(m); } }

    private final StorageService storage;
    private final DecompilationOrchestrator orchestrator;
    private final SourceValidator validator;
    private final ConcurrentHashMap<String, Object> locks = new ConcurrentHashMap<>();

    public EngineCompareService(StorageService storage, DecompilationOrchestrator orchestrator, SourceValidator validator) {
        this.storage = storage; this.orchestrator = orchestrator; this.validator = validator;
    }

    /** @param host internal name of the top-level class, e.g. com/acme/Foo */
    public Alternate decompile(String jobId, String host, String engine) throws IOException {
        String eng = engine == null ? "" : engine.toUpperCase(Locale.ROOT);
        if (!ENGINES.contains(eng)) throw new IllegalArgumentException("engine must be one of " + ENGINES);
        if (!validHost(host)) throw new IllegalArgumentException("Invalid class path");
        Path work = storage.workDir(jobId);
        Path classes = work.resolve("classes");
        if (!Files.isDirectory(classes)) throw new NoSuchFileException("work/classes");
        Path out = work.resolve("alt").resolve(eng);
        Path file = out.resolve(host + ".java");
        String simple = host.substring(host.lastIndexOf('/') + 1);
        String pkg = host.contains("/") ? host.substring(0, host.lastIndexOf('/')).replace('/', '.') : "";
        synchronized (locks.computeIfAbsent(jobId + "|" + eng + "|" + host, k -> new Object())) {
            if (!Files.isRegularFile(file)) {
                if (!orchestrator.available(eng)) throw new Unavailable(eng + " is not available on this node (decompiler jar not found)");
                List<Path> libs = libraries(work.resolve("nested"));
                orchestrator.decompileOne(eng, classes, libs, host, out, work.resolve("alt-" + eng.toLowerCase(Locale.ROOT) + ".log"), () -> false);
            }
            if (!Files.isRegularFile(file)) return new Alternate(eng, SourceValidator.MISSING, List.of("the engine produced no output for this class"), "");
            if (Files.size(file) > MAX_BYTES) throw new TooLarge("Source file is larger than " + MAX_BYTES / 1024 / 1024 + " MB");
            SourceValidator.Check c = validator.check(file, pkg, simple);
            return new Alternate(eng, c.status(), c.issues(), Files.readString(file));
        }
    }

    static boolean validHost(String h) {
        if (h == null || h.isEmpty() || h.length() > 512 || h.startsWith("/") || h.contains("\\") || h.contains("\0") || h.contains(":")) return false;
        for (String seg : h.split("/", -1)) if (seg.isEmpty() || seg.equals(".") || seg.equals("..")) return false;
        return true;
    }

    private static List<Path> libraries(Path nested) throws IOException {
        if (!Files.isDirectory(nested)) return List.of();
        try (Stream<Path> s = Files.walk(nested)) { return s.filter(p -> p.toString().endsWith(".jar")).sorted().toList(); }
    }
}

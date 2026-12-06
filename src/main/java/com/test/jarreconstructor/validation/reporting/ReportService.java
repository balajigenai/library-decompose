package com.test.jarreconstructor.validation.reporting;

import com.test.jarreconstructor.common.Json;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class ReportService {
    private static final Set<String> READABLE = Set.of("analysis.json", "decompilation.json", "validation.json",
            "dependencies.json", "resources.json", "summary.json", "equivalence.json", "previous-run.json");

    public void write(Path dir, String name, Object value) throws IOException {
        Files.createDirectories(dir);
        Files.write(dir.resolve(name), Json.MAPPER.writeValueAsBytes(value));
    }

    public Optional<JsonNode> read(Path dir, String name) {
        if (!READABLE.contains(name)) return Optional.empty();
        Path f = dir.resolve(name);
        try {
            return Files.isRegularFile(f) ? Optional.of(Json.MAPPER.readTree(f.toFile())) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}

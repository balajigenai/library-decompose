package com.test.jarreconstructor.reconstruction.project;

import java.util.List;
import java.util.Map;

import com.test.jarreconstructor.dependency.model.DependencyRecord;

public final class ReadmeGenerator {
    private ReadmeGenerator() {}

    public static String generate(String originalName, String sha256, String status, Map<String, Long> counts,
                                  List<DependencyRecord> deps, List<String> warnings, String buildSummary) {
        StringBuilder s = new StringBuilder();
        s.append("# Reconstructed project from `").append(originalName).append("`\n\n");
        s.append("> **Decompiled output, not the original source.** Names of locals, comments, generics and formatting are\n");
        s.append("> approximations. Review and test before use. Reconstruct only archives you are licensed to reconstruct.\n\n");
        s.append("- Input SHA-256: `").append(sha256).append("`\n- Job result: **").append(status).append("**\n\n");
        s.append("## Source files\n\n");
        counts.forEach((k, v) -> s.append("- ").append(k).append(": ").append(v).append('\n'));
        s.append("\nPer-class detail: `reports/decompilation.json`.\n\n## Build\n\n").append(buildSummary).append("\n\n");
        s.append("```\nmvn -B clean compile\n```\n\n");
        s.append("`pom.xml` lists every library found in the archive and is the baseline. If `pom-tidy.xml` is present it is a shorter proposal\n");
        s.append("(starters instead of one entry per library) for your team to verify; it is not built or validated by the platform.\n");
        s.append("Compare `mvn -o dependency:tree` of both before using it, for example `mvn -o -f pom-tidy.xml dependency:tree`.\n\n## Dependencies\n\n");
        long unresolved = deps.stream().filter(d -> !d.isJdk() && (!d.hasCoordinates() || "UNRESOLVED".equals(d.confidence()))).count();
        s.append("Confidence levels: CONFIRMED (embedded Maven metadata / bundled jar), HIGH (known class mapping or file name),\n");
        s.append("PROBABLE (group or name only), UNRESOLVED (no artifact identified). ").append(unresolved)
                .append(" dependencies need manual attention; see `reports/dependencies.json`.\n\n");
        s.append("| Dependency | Version | Confidence | Resolution |\n|---|---|---|---|\n");
        for (DependencyRecord d : deps) {
            if (d.isJdk()) continue;
            String name = d.groupId() != null || d.artifactId() != null ? d.groupId() + ":" + d.artifactId() : "(unidentified)";
            s.append("| ").append(esc(name)).append(" | ").append(d.version() == null ? "-" : esc(d.version())).append(" | ")
                    .append(d.confidence()).append(" | ").append(d.resolution()).append(" |\n");
        }
        if (!warnings.isEmpty()) {
            s.append("\n## Warnings\n\n");
            for (String w : warnings) s.append("- ").append(w.replace("\n", " ")).append('\n');
        }
        return s.toString();
    }

    private static String esc(String v) { return v.replace("|", "\\|"); }
}

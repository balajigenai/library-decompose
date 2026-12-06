package com.zolkric.jarreconstructor.dependency.resolver;

import com.zolkric.jarreconstructor.dependency.model.DependencyRecord;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Decides, per dependency, whether Maven could resolve it from the approved repository. It does not download anything:
 * RESOLVED (in approved repo), BUNDLED (only as a nested jar), NOT_IN_REPOSITORY, UNRESOLVED_VERSION,
 * UNRESOLVED_COORDINATES, CONFLICT, NOT_APPLICABLE (JDK).
 */
public final class DependencyResolver {
    private DependencyResolver() {}

    public static List<DependencyRecord> resolve(List<DependencyRecord> deps, Path approvedRepo) {
        List<DependencyRecord> out = new ArrayList<>(deps.size());
        for (DependencyRecord d : deps) {
            String r;
            if (d.isJdk()) r = "NOT_APPLICABLE";
            else if ("CONFLICT".equals(d.resolution())) r = "CONFLICT";
            else if (d.groupId() == null || d.artifactId() == null) r = "UNRESOLVED_COORDINATES";
            else if (d.version() == null) r = "UNRESOLVED_VERSION";
            else if (inRepo(approvedRepo, d)) r = "RESOLVED";
            else if ("NESTED".equals(d.type())) r = "BUNDLED";
            else r = "NOT_IN_REPOSITORY";
            out.add(d.withResolution(r));
        }
        return out;
    }

    static boolean inRepo(Path repo, DependencyRecord d) {
        if (repo == null) return false;
        Path dir = repo.resolve(d.groupId().replace('.', '/')).resolve(d.artifactId()).resolve(d.version());
        String base = d.artifactId() + "-" + d.version();
        return Files.exists(dir.resolve(base + ".jar")) || Files.exists(dir.resolve(base + ".pom"));
    }
}

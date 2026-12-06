package com.zolkric.jarreconstructor.dependency.model;

import java.util.List;
import java.util.Map;

public record DependencyReport(List<DependencyRecord> dependencies, List<Map<String, Object>> versionConflicts,
                               List<Map<String, Object>> duplicateClasses, List<String> jdkModules,
                               EmbeddedCoordinates mainCoordinates, List<EmbeddedCoordinates> allEmbeddedCoordinates,
                               List<String> notes) {

    public record EmbeddedCoordinates(String groupId, String artifactId, String version) {}
}

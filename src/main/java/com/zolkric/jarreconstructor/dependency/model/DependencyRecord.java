package com.zolkric.jarreconstructor.dependency.model;

/**
 * One identified dependency. Confidence levels follow the design: CONFIRMED (1), HIGH (2), PROBABLE (3), UNRESOLVED (4).
 * Type is JDK, EXTERNAL (referenced or declared, not bundled) or NESTED (bundled JAR inside the archive).
 */
public record DependencyRecord(String groupId, String artifactId, String version, String type, String method,
                               String confidence, String resolution, String evidence, String scope) {

    public static final String CONFIRMED = "CONFIRMED";
    public static final String HIGH = "HIGH";
    public static final String PROBABLE = "PROBABLE";
    public static final String UNRESOLVED = "UNRESOLVED";

    public DependencyRecord withResolution(String r) {
        return new DependencyRecord(groupId, artifactId, version, type, method, confidence, r, evidence, scope);
    }

    public boolean hasCoordinates() { return groupId != null && artifactId != null && version != null; }

    public boolean isJdk() { return "JDK".equals(type); }

    public String ga() { return groupId + ":" + artifactId; }
}

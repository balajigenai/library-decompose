package com.zolkric.jarreconstructor.api.response;

public record DependencyItem(String groupId, String artifactId, String version, String dependencyType,
                             String identificationMethod, String confidenceLevel, String resolutionStatus,
                             String evidence) {}

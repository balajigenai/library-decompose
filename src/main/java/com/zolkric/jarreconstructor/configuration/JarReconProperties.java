package com.zolkric.jarreconstructor.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "jarrecon")
public record JarReconProperties(String mode, boolean attestationRequired, Storage storage, Limits limits,
                                 Worker worker, Decompiler decompiler, Validation validation,
                                 Download download, RateLimit rateLimit) {
    public record Storage(String baseDir) {}
    public record Limits(int maxEntries, long maxUncompressedMb, long maxEntryMb, int maxRatio, int maxNestedJars,
                        int maxActiveJobsPerOwner) {
        public long maxUncompressedBytes() { return maxUncompressedMb * 1024 * 1024; }
        public long maxEntryBytes() { return maxEntryMb * 1024 * 1024; }
    }
    public record Worker(int concurrency, long pollIntervalMs, long heartbeatMs, long recoveryIntervalMs,
                         long cleanupIntervalMs, int leaseSeconds, int maxAttempts) {}
    public record Decompiler(String vineflowerJar, String cfrJar, int timeoutMinutes, int memoryMb) {}
    public record Validation(String mavenCommand, String localRepo, int timeoutMinutes, String compilerPluginVersion,
                             boolean offline, String mirrorUrl, boolean repairEnabled, int maxRepairClasses) {}
    public record Download(int retentionHours) {}
    public record RateLimit(int requestsPerMinute) {}
}

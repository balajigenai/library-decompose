package com.zolkric.jarreconstructor.job.domain;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "dependency_inventory")
public class DependencyInventory {
    @Id public UUID id;
    public UUID jobId;
    public String groupId;
    public String artifactId;
    public String version;
    public String dependencyType;
    public String identificationMethod;
    public String confidenceLevel;
    public String resolutionStatus;
    @Column(columnDefinition = "text") public String evidence;
}

package com.zolkric.jarreconstructor.job.domain;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "jar_class_inventory")
public class ClassInventory {
    @Id public UUID id;
    public UUID jobId;
    public String className;
    public String packageName;
    @Column(columnDefinition = "text") public String classFilePath;
    public Integer classVersion;
    public String decompilationStatus;
    public String selectedEngine;
    @Column(columnDefinition = "text") public String generatedSourcePath;
    public String compilationStatus;
}

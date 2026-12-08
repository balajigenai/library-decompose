# dependency-analysis Specification

## Purpose

TBD: Update Purpose after archive

## Requirements

### Requirement: Versions inherited from a supplied parent pom
Dependencies declared in an embedded pom without a version SHALL get the version from the pom's own dependencyManagement, then from its parent chain
(uploaded poms first, then the approved repository). A version that cannot be determined SHALL stay empty.

#### Scenario: Parent supplied
- **WHEN** the embedded pom has a parent and the parent pom is uploaded with the JAR
- **THEN** a version-less dependency managed by that parent gets its version and the evidence names the parent pom

#### Scenario: Parent missing
- **WHEN** the parent is neither uploaded nor in the approved repository
- **THEN** the dependency keeps no version and the analysis notes name the parent and ask for it to be uploaded

### Requirement: Uploaded poms are validated
Each uploaded pom SHALL be a pom with plain-value coordinates, at most 2 MB, at most 10 per job; otherwise the upload is rejected with `BAD_PARENT_POM`.

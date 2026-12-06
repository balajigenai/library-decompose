# pom-generation Specification

## Purpose
TBD: Update Purpose after archive.

## Requirements

### Requirement: A second, tidier pom is offered for verification
Every job that writes the project's `pom.xml` SHALL also write `pom-tidy.xml` in the same folder. `pom.xml` SHALL be identical to what it would be without this feature, and the platform's builds SHALL use only `pom.xml`.

#### Scenario: Both poms in the download
- **WHEN** a job finishes and the project is packaged
- **THEN** the project contains `pom.xml` and `pom-tidy.xml`

#### Scenario: The tidy pom fails to build
- **WHEN** building the tidy pom raises an error
- **THEN** the job still completes, no `pom-tidy.xml` is written, and a warning names the reason

### Requirement: The tidy pom never changes a version silently
The tidy pom SHALL list, or cover through a named starter or library, every non-JDK dependency of the shipped pom that has complete coordinates. A dependency SHALL be left out or have its version omitted only when the version managed by the parent in the approved repository is known and equal to the generated version.

#### Scenario: Managed and equal
- **WHEN** a covered dependency has the same version as the parent manages
- **THEN** it is not listed separately and the starter that brings it is named in a comment

#### Scenario: Managed but different
- **WHEN** the parent manages another version than the generated pom has
- **THEN** the dependency is kept with its version and a comment names the managed version

#### Scenario: Not managed
- **WHEN** the parent does not manage the dependency
- **THEN** it is kept with its version

#### Scenario: Parent or BOM not available
- **WHEN** the Boot parent or its BOM is not in the approved repository, or the application has no Boot parent
- **THEN** no dependency is replaced; the entries are sorted and grouped and keep their versions, and the header says why

### Requirement: The tidy pom explains itself
The tidy pom SHALL state in its header that it is a proposal, which choices were inferred, and how to verify it against `pom.xml`. Dependencies without full coordinates SHALL remain visible as comments that name the group and artifact when known.

#### Scenario: Unresolved entries
- **WHEN** a dependency has no coordinates
- **THEN** it appears in one TODO block and is not turned into an active dependency

### Requirement: Every entry is accounted for
The job SHALL record in `reports/tidy-pom.json`, for every dependency of the shipped pom, whether it was kept, covered by a named starter or library, left as a TODO or excluded.

#### Scenario: Accounting
- **WHEN** the tidy pom is written
- **THEN** the number of recorded entries equals the number of non-JDK dependencies of the shipped pom

### Requirement: The tidy pom is built offline and deterministically
Building the tidy pom SHALL use only the dependency list and the approved local repository, and the same input SHALL give the same output.

#### Scenario: Same input twice
- **WHEN** the tidy pom is built twice from the same input
- **THEN** both results are identical

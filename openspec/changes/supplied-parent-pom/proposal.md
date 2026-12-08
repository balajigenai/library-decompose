## Why
A JAR built with Maven carries its own pom, but that pom often inherits versions from a parent pom or a BOM that is not inside the JAR. The analysis then lists
those dependencies without a version and the compile fails. The parent is usually available to the team, so it can be supplied.

## What changes
- The upload accepts up to 10 optional parent or BOM pom files (each at most 2 MB). Each must be a usable pom with plain-value coordinates (400 `BAD_PARENT_POM`).
  They are stored in the job folder (`supplied-poms/`) and survive reruns.
- Dependency analysis resolves the embedded pom's missing versions in this order: the version written in the dependency, the pom's own dependencyManagement,
  then the parent chain (supplied poms first, then the approved repository), including properties and imported BOMs.
- Anything still unknown stays without a version (nothing is guessed). A row's evidence says where a version came from. When the parent is not available, the
  analysis notes name it and say to upload it.

Not in this change: adding poms to an existing job (rerun with new poms), inherited `<dependencies>` of the parent (only versions and properties are inherited),
settings or profiles.

## Impact
`ManagedVersions` (supplied poms, properties, index), `EmbeddedMetadataReader`, `DependencyAnalyzer.Input`, `ReconstructionPipeline`, `JobIntakeService`, `JobController`,
`upload.component.ts`, `api.service.ts`. No schema change, no network.

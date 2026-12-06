# Design

## Context

`PomGenerator.shipped` writes one entry per dependency record. A fat JAR contains the whole runtime closure, so the pom is flat and repeats versions that the Spring Boot parent already manages. The validation pom and the platform's build checks use only `pom.xml`.

## Goals / Non-Goals

**Goals:** a shorter pom a team can read and compare with the baseline; no silent change of any version; offline; failure isolated.

**Non-Goals:** replacing `pom.xml`, proving that the tidy pom builds, inferring what the original author declared with certainty.

## Decisions

- **Two files.** `pom.xml` is untouched. `pom-tidy.xml` is a new file in the project folder. Maven ignores it unless asked with `-f`.
- **Same input.** The tidy pom is built from the dependency list the shipped pom was built from, so owner corrections apply to both.
- **Managed versions from the approved repository.** A reader loads the parent pom chain and imported BOMs from the local repository (properties, `dependencyManagement`, `import` scope, depth limit, cycle guard) and answers "which version does the parent manage for group:artifact". Nothing is downloaded. If a pom is missing the reader says so and answers only for what it found.
- **Equivalence rule.** An entry is dropped from the tidy pom only when (a) a chosen starter or library covers it, and (b) the managed version is known and equals the generated version. An entry whose managed version differs is kept with its version and a comment. An entry the BOM does not manage is kept with its version. A version is omitted from a kept entry only when the managed version equals it.
- **Starter rules.** A hand-maintained resource lists, per starter or library: the artifacts whose presence selects it and the artifacts it brings with it. A starter-kind rule also brings a shared base set (spring-boot, logging, spring-core and so on). Candidates fully covered by a larger candidate are dropped (for example the security starter inside the OAuth2 resource server starter). This table is the main source of error; the header and the checklist say so, and any entry it does not name is simply kept.
- **Fallback layout.** Without a Boot parent or without the BOM, no consolidation happens. Entries are sorted by group and artifact, grouped as "confirmed or high" and "needs checking", versions shared by three or more entries of one group move to a property, and TODO entries are merged into one block (identical lines are counted).
- **TODO entries.** Entries without full coordinates stay as comments. The tidy pom names the group and artifact when known, which the shipped pom does not, and notes when a name matches something a chosen starter brings.
- **Build section.** With a Boot parent the tidy pom needs only the Boot plugin with the main class; the compiler plugin, release and encoding come from the parent through `java.version`. Without one it keeps the compiler plugin and release property of the shipped pom, minus validation-only settings.
- **Excluded.** `spring-boot-jarmode-tools` is added by the repackage step and is not listed.
- **Accounting.** The generator returns, for every input entry, one of: kept, covered by (name), TODO, excluded. This is written to `reports/tidy-pom.json` and is what the tests check, so no entry can disappear unrecorded.
- **Failure isolation.** Any exception while building the tidy pom is caught in the pipeline, recorded as a warning, and the job continues.
- **Rename.** No change needed: the package rename already treats every `.xml` file as text, so `pom-tidy.xml` follows a rename like `pom.xml`. A test now pins this.

## Risks / Trade-offs

- The starter table may name an artifact a starter does not really bring. The effect is a tidy pom that lacks a library. The checklist compares `mvn -o dependency:tree` of both poms, and the header says to do it.
- The starter choice is an inference: the JAR cannot show what the author declared. The original pom inside the JAR is the authority.
- The tidy pom needs the starter poms in the approved repository to build offline. The shipped pom does not.
- Two poms can drift if edited separately; the README of the project says which is authoritative.

## Migration Plan

No schema change. Jobs created earlier simply have no tidy pom.

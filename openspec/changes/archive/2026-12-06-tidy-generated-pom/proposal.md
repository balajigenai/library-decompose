# Proposal

## Why

The generated `pom.xml` lists every library found in the JAR as a separate dependency with its version written out. For a Spring Boot fat JAR that is 100 or more entries, most of them transitive, which is hard for a team to review. The generated pom is the right baseline because it mirrors what the JAR contains, but a team also needs a shorter pom to compare it with.

## What Changes

- Every job that writes `pom.xml` also writes `pom-tidy.xml` next to it. `pom.xml` is unchanged and stays the baseline; `pom-tidy.xml` is a proposal for team verification and is never used by the platform's own builds.
- The tidy pom is built only from the same dependency list (after any owner corrections), the same coordinates and the approved local repository.
- For a Spring Boot application whose parent pom and BOM are in the approved repository, related libraries are replaced by the starter or library that brings them, and a version is left out only when the BOM-managed version is proven equal to the generated one. Anything that cannot be proven stays listed with its version.
- Otherwise (no Boot parent, or the BOM is not in the repository) the tidy pom is a cleaner layout of the same entries: sorted, grouped by confidence, repeated versions in properties, TODO entries in one block.
- The tidy pom's header states that it is a proposal, what was inferred, and how to verify it. A `reports/tidy-pom.json` file records, for every generated entry, where it went in the tidy pom.
- Failure to build the tidy pom never fails the job; a warning is recorded instead.

Out of scope: changing `pom.xml`, building or validating the tidy pom inside the platform, computing full transitive closures from starter poms, pruning libraries the author declared directly, test-scope inference, a UI for the tidy pom.

## Capabilities

### New Capabilities

- `pom-generation`: the shipped pom and the tidy pom proposal.

### Modified Capabilities

None.

## Impact

- Backend: three plain-code classes (managed versions reader, starter rules, tidy pom generator), one resource file for the starter rules, a few lines in the pipeline; a test that `pom-tidy.xml` is treated as a text file by the rename (it already is, as an `.xml` file).
- Output: one more file in the project zip and one more report file.
- No schema change, no new dependency, no network access.
- Verification: unit tests including a fixture based on a real Spring Boot sample, `mvn -B package`, and a real job whose two poms the team compares with `mvn -o dependency:tree`.

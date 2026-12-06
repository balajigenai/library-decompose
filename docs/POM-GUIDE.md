# Reading and tidying the downloaded pom

This guide explains why the `pom.xml` in a downloaded project lists many separate dependencies, and how to reduce them by hand. It describes how the platform behaves today; it does not change it.

## Why the pom is so detailed

The platform rebuilds a pom from what it can find inside the JAR, not from the original author's build files. Those files are not in a JAR, so the original structure (parent poms, BOMs, version properties, starters) is lost. What is left is the list of libraries the JAR actually contains or refers to. The generated pom therefore:

- lists **one `<dependency>` per library**, each with its own group, artifact and version written out;
- includes **libraries bundled inside the JAR** (nested JARs, as in a fat or Spring Boot JAR) as ordinary dependencies. A bundled JAR already contains the libraries it needs, so the list is flat and includes things the original author never declared directly (transitive dependencies);
- keeps **no `dependencyManagement`, no BOM and no version properties**, so every version is repeated inline;
- writes **a comment above each dependency** with its confidence level, how it was identified and its resolution status;
- writes **a `TODO` comment instead of a dependency** when the coordinates could not be determined, so nothing is silently dropped.

JDK modules are never listed.

## How to read each entry

The comment above an entry looks like `CONFIRMED, EMBEDDED, RESOLVED`: confidence, identification method, resolution.

| Confidence | Meaning |
|---|---|
| CONFIRMED | Embedded Maven metadata, or a bundled JAR with known coordinates |
| HIGH | Known package-to-library mapping, or a file name with a version |
| PROBABLE | Partial evidence only; check the version |
| UNRESOLVED | No library identified; the pom has a `TODO` comment |

| Resolution | Meaning |
|---|---|
| RESOLVED | Available in the approved local repository |
| BUNDLED | Only available as a nested JAR inside the original |
| NOT_IN_REPOSITORY | Coordinates known, but not in the approved local repository |
| UNRESOLVED_VERSION / UNRESOLVED_COORDINATES | Version or coordinates missing |
| CONFLICT | The JAR contains more than one version |

Entries below CONFIRMED must be checked before you rely on the pom. The Dependencies tab shows the same information, and the job report lists it too.

## Reducing the list by hand

Do these in a copy of the project and rebuild after each step.

1. **Find the real direct dependencies.** Run `mvn dependency:tree`. Libraries that appear as children of another listed library are transitive, and can usually be removed from your pom because Maven brings them in again. (This needs the Maven dependency plugin to be available in your approved repository.)
2. **Check for unused entries.** Run `mvn dependency:analyze`. It reports declared but unused libraries and used but undeclared ones. Treat the result as a hint, not a verdict: reflection and framework scanning can hide real use.
3. **Replace groups of related libraries with one aggregator.** Several `spring-*` entries from one release can usually be replaced by the matching starter or by the Spring Boot parent. Several libraries of one family (Jackson, Netty, Jetty, Log4j, Hibernate) are normally covered by one BOM.
4. **Move repeated versions into properties or `dependencyManagement`.** Define the version once, for example `<jackson.version>`, and reference it. A BOM import does the same for a whole family.
5. **Fix scopes.** Everything is written as `compile`. Test-only libraries (JUnit, Mockito) should be `test`, and container-provided APIs (servlet) should be `provided`.
6. **Keep libraries that are bundled.** If a library only exists as a nested JAR (BUNDLED), do not remove it unless you have a source for the same version.
7. **Resolve the TODO entries and conflicts.** Use the dependency editor on the Dependencies tab, or edit the pom directly.

After each change run `mvn -B package`. If the result no longer compiles, undo the last step.

## Things to avoid

- Do not change versions to "newer" ones just to simplify the list. The decompiled code was written against the versions in the JAR.
- Do not remove an entry only because its name looks unfamiliar.
- Do not add repositories or download libraries from the internet to fill gaps. Use libraries that are already in your approved local repository.
- Do not treat the pom as a statement of the original project's design. It is an inventory of what was in the JAR.

## Two poms: `pom.xml` and `pom-tidy.xml`

Every downloaded project contains two poms.

| File | What it is |
|---|---|
| `pom.xml` | The baseline. One entry per library found in the archive. The platform builds and validates this one. |
| `pom-tidy.xml` | A shorter **proposal** for your team to verify. The platform does not build or validate it. |

Maven only reads `pom.xml` by default; build the proposal explicitly with `mvn -f pom-tidy.xml ...`.

### How the tidy pom is made

It is built from the same dependency list as `pom.xml` (including corrections set in the dependency editor) and from poms already in your approved local repository. Nothing is downloaded.

- **Spring Boot application whose parent pom and BOM are in the approved repository (mode CONSOLIDATED).** Libraries that a starter brings with it are replaced by that starter, and the starter's comment lists what it replaces. A library is left out, or its version omitted, only when the version the parent manages is known and **equal** to the version in `pom.xml`. If the parent manages a different version, or does not manage the library, the library stays with its version.
- **Anything else (mode LAYOUT_ONLY).** No library is replaced. The entries are sorted, grouped as "confirmed or high" and "needs checking", versions shared by three or more libraries of one group move into properties named `tidy.<group>.version` (prefixed so no property of the parent is overridden), and the TODO entries are merged into one block.
- Entries without full coordinates stay as comments, now with the artifact name when it is known. `spring-boot-jarmode-tools` is not listed because the Boot repackage step adds it.
- The header of the file says which mode was used and why, and lists the checks below.

`reports/tidy-pom.json` records, for every dependency of `pom.xml`, whether it was kept, covered by a named starter or library, left as a TODO, a conflict, a duplicate or excluded.

### What is inferred, not proven

- **Which starters the original author declared.** A JAR cannot show it. The starters are deduced from the libraries present, using a table kept by hand (`src/main/resources/tidy-starters.csv`) for the Spring Boot 3.3 line. If the table names a library a starter does not really bring, the tidy pom lacks that library. Any library the table does not name is simply kept.
- **That it builds.** The proposal needs the starter poms in your approved local repository to build offline; `pom.xml` does not.

### How the team verifies it

1. Run `mvn -o dependency:tree` for `pom.xml` and `mvn -o -f pom-tidy.xml dependency:tree`, and compare artifacts and versions. Differences are expected only for libraries that appear in `pom.xml` without coordinates (they should show up under their real coordinates in the tidy tree).
2. Build with `mvn -B package`, start the application and compare it with the original.
3. Compare the starter list with the original pom inside the JAR (`META-INF/maven/.../pom.xml`). Where they differ, the original wins.
4. When the team agrees, rename `pom-tidy.xml` to `pom.xml` and keep the old one for reference. Until then, say in your project notes which of the two is authoritative, so they do not drift apart.

### Not done

Pruning libraries the author declared directly, inferring test scope, and building or validating the tidy pom inside the platform.

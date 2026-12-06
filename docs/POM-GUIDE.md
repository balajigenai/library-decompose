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

## Possible improvements (not implemented)

Listed so they can be discussed, not because they exist:

- group related libraries under version properties in the generated pom;
- mark entries that look transitive;
- suggest a BOM or starter when many libraries of one family appear;
- put test-only libraries in `test` scope when there is evidence.

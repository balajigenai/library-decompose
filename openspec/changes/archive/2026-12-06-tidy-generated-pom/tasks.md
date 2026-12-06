# Tasks

## 1. Core (plain code)

- [x] 1.1 Add the managed versions reader (parent chain, properties, `dependencyManagement`, `import` BOMs, depth and cycle limits, missing poms reported) and unit-test it with small fixture poms. Verify with `mvn -B -Dtest=ManagedVersionsTest test`.
- [x] 1.2 Add the starter rules (resource file and loader) and the tidy pom generator (consolidation, fallback layout, accounting) and unit-test them, including a fixture based on a real Spring Boot dependency list: every entry accounted for, versions never changed silently, TODO block, properties, escaping, well-formed XML, deterministic output. Verify with `mvn -B -Dtest=TidyPomGeneratorTest,StarterRulesTest test`.

## 2. Pipeline

- [ ] 2.1 Write `pom-tidy.xml` and `reports/tidy-pom.json` after `pom.xml` (failure isolated), and mention the two poms in the generated project README. Verify with `mvn -B package`, then run a real Spring Boot job and compare the two poms with `mvn -o dependency:tree`.

## 3. Documentation and verification

- [ ] 3.1 Update `docs/POM-GUIDE.md` (two poms, how to verify, what is inferred); record the manual check on a real job.

Notes: 1.1 and 1.2 were compiled and run standalone with a small JUnit stand-in (34 cases pass, including the generator on a real Spring Boot dependency list). The sample test uses a fixture parent and BOM that manage exactly the versions in the list, so it proves the logic, not what the real Spring Boot BOM manages; a real run will keep more explicit versions wherever the real BOM differs. 2.1 is written (pipeline hook, README text, rename test) but not compiled or run; it needs `mvn -B package` and a real job. 3.1: `docs/POM-GUIDE.md` is updated; the task stays open until the manual check on a real job is recorded.

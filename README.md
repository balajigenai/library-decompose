# java-jar-reconstruction-platform

Modular monolith (Spring Boot 3.3 / Java 21 / Maven, package `com.zolkric.jarreconstructor`) that takes an uploaded JAR and produces a
reconstructed Maven project: decompiled sources, resources, a pom with confidence-rated dependencies, an isolated compile check, and a zip.

* API mode (`jarrecon.mode=api`) accepts jobs under `/api/v1`; worker mode (`worker`) claims jobs from a PostgreSQL queue
  (`FOR UPDATE SKIP LOCKED`, leases, heartbeats, recovery). `all` runs both.
* The uploaded JAR is never executed. Decompilers, jdeps and Maven run as child processes with a scrubbed environment and timeouts.
* Maven validation is offline against a pre-seeded repository (`scripts/seed-maven-repo.sh`).
* Reconstructing a vendor JAR requires a licence basis and approval reference (`jarrecon.attestation-required`).

## Components
| Component | Where | Role |
|---|---|---|
| Web UI (Angular 18) | `ui/` | Upload, track, inspect and download jobs; served by the API app at `/` |
| REST API (Spring Boot) | `src/main/java/.../api` | `/api/v1/jobs`: create, list (filters), status, reports, classes, dependencies, stages, source, download, cancel, delete; `/api/v1/audit` |
| Worker (same codebase, `mode=worker`) | `src/main/java/.../worker` | Claims queued jobs, runs the pipeline, no inbound HTTP use |
| PostgreSQL | `deploy/compose.yaml` | Job queue, inventories, leases |

    Browser --> API+UI container --> PostgreSQL <-- Worker container (decompilers, jdeps, offline Maven; no internet)

Everything starts with `podman-compose -f deploy/compose.yaml up --build`, then open http://localhost:8080.

## Build and run
    mvn -B package            # copies vineflower.jar and cfr.jar to target/decompilers
    # PostgreSQL required; see deploy/compose.yaml and src/main/resources/application.yml

## Status of this code
Written against the TDD v2.0. See `docs/TESTING.md` for what has and has not been verified, and the limitations below.

## Spring Boot input JARs
A Spring Boot fat JAR (`BOOT-INF/classes`, `BOOT-INF/lib`) is detected from its layout and manifest. Application classes and resources
(`application.properties`/`yml`) are reconstructed, the Boot loader classes are excluded, and bundled libraries become dependencies. The generated
pom inherits `spring-boot-starter-parent` at the version in `Spring-Boot-Version` and adds `spring-boot-maven-plugin` with `Start-Class` as the main
class, so `mvn package` produces a runnable jar. The parent pom must be in the offline repository for the shipped build; add
`org.springframework.boot:spring-boot-starter-parent:<version>:pom` to `seed-deps.txt`. The validation-only build does not use the parent.

## Compile-driven repair

Decompilers lose generic type arguments and restructure control flow, so a few classes may not compile even when every library is present.
After the validation build, classes whose errors are code errors (not missing packages or libraries) are decompiled again with the *other* engine
(Vineflower <-> CFR). A replacement is kept only if that file has fewer errors and no other file got worse; otherwise the original stays.
At most two extra offline Maven builds are used. Results are in `reports/validation.json` (`repairs`) and on the Validation tab, where
common error messages also carry a plain-text hint. Settings: `jarrecon.validation.repair-enabled` (default true) and
`jarrecon.validation.max-repair-classes` (default 50). Nothing here touches the network.

### Source fixes

If errors remain after the engine swap, a second pass tries a few conservative text rewrites on the failing lines:
`for (Foo x : c ? a : List.of())` becomes `List.<Foo>of()` (also `Set.of()`, `Collections.emptyList()/emptySet()`),
`Foo x = expr;` becomes `Foo x = (Foo) (expr);` and `return expr;` gets a cast, each only for the javac message
"Object cannot be converted to Foo". Rewrites are applied together in one trial build and kept per file only when that file has fewer
errors and no other file got worse (same rule as the engine swap). Report: `validation.json` -> `fixes`; each changed class also gets a
"source fix" note in `decompilation.json`. Same switch and limit as the repair (`repair`, `maxRepairClasses`).

## API reference (additions)

All calls are scoped to the caller (`X-Owner-Id`). Errors use the common `{timestamp,status,code,message,path}` body.

| Call | Purpose |
|---|---|
| `POST /api/v1/jobs` (multipart) | New form fields `repair` (default true) and `maxRepairClasses` (0 = server default; a job can lower the server cap, never raise it). Returns `429 QUOTA_EXCEEDED` when the user already has `jarrecon.limits.max-active-jobs-per-owner` queued or running jobs. |
| `GET /api/v1/jobs?status=FAILED,PARTIAL_SUCCESS&q=acme&page&size` | Filter by one or more statuses and by job id or file name (case-insensitive). |
| `GET /api/v1/jobs/{id}/equivalence` | Bytecode similarity report (see below). |
| `GET /api/v1/jobs/{id}/stages` | Stage history with start, end, duration, attempt and error. |
| `GET /api/v1/jobs/{id}/source?path=com/acme/Foo.java` | One decompiled source file (plain text), read from the result archive. Same availability window as the download. |
| `GET /api/v1/jobs/{id}/source/alternate?path=com/acme/Foo.java&engine=CFR` | The same class decompiled on demand with the other engine (cached under the job's work folder), for the Compare toggle in the source viewer. `engine` is `VINEFLOWER` or `CFR`. |
| `DELETE /api/v1/jobs/{id}` | Deletes a finished job and its files (`409 JOB_ACTIVE` while it is still running). |
| `GET /api/v1/audit?jobId=&page&size` | The caller's audit trail (create, download, cancel, delete), newest first. Kept after a job is deleted. Database migration `V3` adds the table. |

## Rename packages and classes (phase 2)

Local-only refactor of a finished job's project; the original `result.zip` is never touched and Git is not involved. Mapping file (JSON):

```json
{ "packages": [ { "from": "com.vendor.old", "to": "com.mycompany.neu" } ],
  "classes":  [ { "from": "com.vendor.old.Foo", "to": "Widget" } ] }
```

* `from` of a class is its **original** fully qualified name; `to` is the new simple name (top-level classes only).
* Packages: package/import lines, qualified names, string literals and text resources (XML, properties, `spring.factories`, `META-INF/services`, `pom.xml`) are rewritten; files and resource folders are moved to match. `com.old` never matches `com.older`.
* Classes: the declaration, file name and every qualified reference change; the simple name changes in code only where it certainly means that class (same package, explicit import or wildcard import). Occurrences in strings and comments are reported as warnings and left alone, as are Spring bean-name effects (`@Component` etc. without an explicit name).
* Conflicts (name already exists, unknown class, invalid identifier, swap/chain such as A->B and B->A, two files to one path) stop the apply step.
* **Dry run first**: `POST /api/v1/jobs/{id}/rename/preview` returns moves, edited files with replacement counts, warnings and conflicts and writes nothing.
  `POST /api/v1/jobs/{id}/rename?verify=false` writes `renamed.zip` (plus `rename/mapping.json`, `rename/plan.json`) beside the job; `verify=true` also rebuilds it with the shipped `pom.xml` (can take minutes; a failure may be a dependency problem that already existed). `GET /api/v1/jobs/{id}/rename/download` returns the zip.
* The Rename tab on the job page does the same with a mapping editor, load/save of the mapping file and a plan view.
* Text based, not a Java parser: review the warnings, and rebuild. Local variables or fields that happen to share a renamed class's simple name inside a file that resolves it are renamed too.

## Quality loop

A known-answer corpus, a run script and a baseline gate measure every change to the pipeline (compile rate, bytecode similarity, repairs). See `docs/QUALITY.md`.

## Bytecode similarity check

When the reconstructed project compiles completely, the classes compiled from it are compared with the original classes and the result is written to
`reports/equivalence.json` (`GET /api/v1/jobs/{id}/equivalence`, shown on the Validation tab).
For every class it compares the structure (modifiers, super type, interfaces, fields, methods) and the behaviour (which methods are called, which fields are
read or written, which types are created or cast, constants, branches, throws, lambdas). Line numbers, local variable slots and instruction order are ignored.
Anonymous classes and lambda bodies are folded into their enclosing class because their numbering is not stable.
Score = 40% structure + 60% behaviour. Status: IDENTICAL, HIGH (90%+), MEDIUM (70-90%), LOW, MISSING.

This is a similarity measure, not a proof of equivalence: a different compiler version or a decompiler rewrite can change instruction details without changing
behaviour, and two different programs can score high. It is not computed when the build fails, because there are no compiled classes then.

## Known limitations
* One JAR per job; multi-release variants are reported, not reconstructed; no library fingerprinting (Level 2 dependency
  identification uses a package table and file names); no runtime validation.
* Decompiled code may not compile or behave identically; partial/failed classes are listed per class in the reports.

## Web UI (Angular 18)
Source in `web/`. Screens: **New job** (drag-and-drop upload, entitlement attestation, decompiler/build options), **Jobs** (all your
jobs with live status), **Job detail** (stage tracker with live progress, cancel, download, and tabs for Overview, Classes, Dependencies
with confidence badges, and Validation with compiler errors / missing packages).

    cd web && npm install
    npm start                 # http://localhost:4200, proxies /api to http://localhost:8080
    npm run build:embed       # builds and copies into src/main/resources/static; Spring Boot then serves the UI at /

Notes: hash routing (no server fallback rules needed); the user id box in the header is sent as `X-Owner-Id`, matching the API's current
owner resolution, so swap `ownerInterceptor` in `web/src/app/api.service.ts` for a bearer token when real authentication is added.
The Jobs page uses `GET /api/v1/jobs?page&size` (newest first, scoped to the user). A prebuilt copy of the UI is
already in `src/main/resources/static`.

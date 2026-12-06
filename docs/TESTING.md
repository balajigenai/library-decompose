# Testing

## 1. Unit tests (no database, no network)
    mvn -B test
Covers source validation, compiler-diagnostic parsing, dependency resolution/mapping, and the job state machine.

## 2. Smoke test of the whole stack
    mvn -B package -DskipTests
    podman-compose -f deploy/compose.yaml up --build     # needs m2-seed/ (scripts/seed-maven-repo.sh) for the worker image
    curl -H 'X-Owner-Id: tester' -F file=@sample.jar -F decompilerStrategy=VINEFLOWER -F validationEnabled=true \
         -F fallbackEnabled=true -F includeNestedJars=true -F licenseBasis=OWNED -F approvalReference=TICKET-1 \
         http://localhost:8080/api/v1/jobs
    curl -H 'X-Owner-Id: tester' http://localhost:8080/api/v1/jobs/JOB-1001
    curl -H 'X-Owner-Id: tester' -o result.zip http://localhost:8080/api/v1/jobs/JOB-1001/download

## 3. Checking the result
Open `reports/decompilation.json`, `reports/dependencies.json`, `reports/validation.json` in the zip. Then `mvn -B clean compile` inside
the unzipped project. Behavioural equivalence with the original JAR is NOT proven by compilation: write characterization tests
against the original JAR and run them against the rebuilt one.

## TDD scenario map
TC01 valid JAR, TC02 library JAR, TC03 Spring Boot JAR, TC04 nested JARs, TC05 corrupt archive, TC06 ZIP Slip,
TC07 too many entries / size / ratio, TC08 decompiler fallback, TC09 missing dependency, TC10 compile failure,
TC11 cancel, TC12 worker crash recovery, TC13 download expiry, TC14 rate limit, TC15 idempotency.
Automated here: TC05/06/07 partially via ArchiveGuard/Fs, TC08 (verified manually with a fake engine), and unit-level parts of TC09/TC10.
The remaining scenarios need a running PostgreSQL + worker and are manual.

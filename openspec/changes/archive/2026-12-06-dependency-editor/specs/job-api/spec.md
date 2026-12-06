# Spec Delta

## ADDED Requirements

### Requirement: A job can carry dependency corrections
The API SHALL let the owner of a re-runnable job read and replace a list of dependency corrections, and SHALL apply them to every run of that job.

#### Scenario: Read corrections
- **WHEN** the owner requests the corrections of a job
- **THEN** the saved list is returned, empty when none exist

#### Scenario: Replace corrections
- **WHEN** the owner sends a valid list for a job that ended partially successful or failed and whose stored JAR exists
- **THEN** the list replaces the saved one and an audit event is recorded

#### Scenario: Job cannot be re-run
- **WHEN** the job is running, completed or cancelled, or its stored JAR is gone
- **THEN** the request is refused with a 409 error and nothing is saved

#### Scenario: Invalid correction
- **WHEN** a value has disallowed characters, a duplicate group and artifact, targets a JDK entry, or the list has more than 200 entries
- **THEN** the request is refused with a 400 error naming the first problem and nothing is saved

#### Scenario: Another caller's job
- **WHEN** a caller uses a job owned by someone else
- **THEN** the response is the same not-found error as for a missing job

### Requirement: Corrections shape the next run
A run SHALL apply saved corrections after automatic analysis and before dependency resolution.

#### Scenario: Corrected coordinates
- **WHEN** a correction sets coordinates for an unidentified dependency
- **THEN** the dependency list and the shipped pom contain those coordinates, marked as user-supplied

#### Scenario: Excluded dependency
- **WHEN** a correction excludes a dependency
- **THEN** it does not appear in the shipped pom

#### Scenario: Not available offline
- **WHEN** a corrected dependency is not in the approved local repository
- **THEN** it is reported as not in the repository, and nothing is downloaded

#### Scenario: No corrections
- **WHEN** a job has no saved corrections
- **THEN** the run behaves exactly as before

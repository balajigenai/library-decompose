# job-api Specification

## Purpose

Defines how a finished job can be run again and how its previous outcome is reported.

## Requirements

### Requirement: A finished job can be re-run with repair
The API SHALL let the owner re-run a job whose status is partially successful or failed from the JAR already stored for it, with repair switched on, without accepting a new upload.

#### Scenario: A partial job is re-run
- **WHEN** the owner asks to re-run a partially successful job
- **THEN** the job returns to the queue with cleared progress, completion time and error message, runs the full reconstruction again with repair on, and its results are replaced when it finishes

#### Scenario: A job that is not eligible
- **WHEN** the job is completed, queued, running or cancelled
- **THEN** the request is refused with a 409 error naming the current status and the job is unchanged

#### Scenario: The stored JAR is gone
- **WHEN** the stored input for the job no longer exists
- **THEN** the request is refused with a 409 error with its own code and the job is unchanged

#### Scenario: Another caller's job
- **WHEN** a caller asks to re-run a job owned by someone else
- **THEN** the response is the same not-found error as for a missing job

### Requirement: The previous outcome is kept
The API SHALL keep the outcome that a re-run replaces and report it on request.

#### Scenario: Outcome after a re-run
- **WHEN** a job has been re-run
- **THEN** the previous outcome reports the earlier job status, build status and compile error count, and when it was recorded

#### Scenario: No earlier run
- **WHEN** a job has never been re-run
- **THEN** the previous-outcome request returns a 404 error with the code NO_PREVIOUS_RUN

### Requirement: A re-run does not change licence handling
A re-run SHALL NOT change the licence basis or approval reference of the job, accept new input, or use any network access.

#### Scenario: Licence data after a re-run
- **WHEN** a job is re-run
- **THEN** its licence basis and approval reference are unchanged and the same stored JAR is used

### Requirement: A re-run is audited
The system SHALL record who re-ran which job.

#### Scenario: Audit entry
- **WHEN** a re-run is accepted
- **THEN** an audit event for the caller and job is recorded

### Requirement: A finished job has a downloadable report
The API SHALL provide a single report for a finished job, as HTML or JSON, built from the results stored for that job.

#### Scenario: HTML report
- **WHEN** the owner requests the report of a finished job without choosing a format or with format html
- **THEN** the response is an HTML attachment named after the job that summarizes the job, analysis, decompilation, validation, repairs, fixes, similarity, dependencies, warnings and previous run where they exist

#### Scenario: JSON report
- **WHEN** the owner requests the report with format json
- **THEN** the response is a JSON attachment with the same sections

#### Scenario: Unfinished job
- **WHEN** the job is queued or running
- **THEN** the request is refused with a 409 error and no report is produced

#### Scenario: Unknown format
- **WHEN** the format is neither html nor json
- **THEN** the request is refused with a 400 error naming the format

#### Scenario: Another caller's job
- **WHEN** a caller requests the report of a job owned by someone else
- **THEN** the response is the same not-found error as for a missing job

### Requirement: Reports are complete about what exists
The report SHALL include every section that has a stored result and name the sections that have none.

#### Scenario: A stored result is missing
- **WHEN** a job has no stored similarity result
- **THEN** the report omits that section and lists it as not available

#### Scenario: Many compiler errors
- **WHEN** the build produced more than 200 compiler errors
- **THEN** the report lists the first 200 and states the total

### Requirement: Reports contain no source code
The report SHALL NOT contain decompiled source code or the project files.

#### Scenario: Source fixes
- **WHEN** source fixes were applied
- **THEN** the report lists the file, rule, line, outcome and reason but not the code before or after the change

### Requirement: Reports are safe to open and need no network
The HTML report SHALL be one self-contained page that escapes all values, runs no scripts and loads nothing from the network, and building a report SHALL use only stored results.

#### Scenario: Hostile text in a value
- **WHEN** a file name or message contains markup
- **THEN** it is shown as text and not interpreted

### Requirement: Report downloads are audited
The system SHALL record who downloaded which report.

#### Scenario: Audit entry
- **WHEN** a report is downloaded
- **THEN** an audit event for the caller and job is recorded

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

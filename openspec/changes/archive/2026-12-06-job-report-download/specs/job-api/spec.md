# Spec Delta

## ADDED Requirements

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

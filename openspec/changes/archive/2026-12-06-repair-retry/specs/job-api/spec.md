# Spec Delta

## Purpose

Defines how a finished job can be run again and how its previous outcome is reported.

## ADDED Requirements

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

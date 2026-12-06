# Spec Delta

## ADDED Requirements

### Requirement: The job page offers report downloads
The job page SHALL offer HTML and JSON report downloads for finished jobs.

#### Scenario: A finished job
- **WHEN** a job that has finished is shown
- **THEN** "Report (HTML)" and "Report (JSON)" actions are available

#### Scenario: An unfinished job
- **WHEN** the job is queued or running
- **THEN** the report actions are not shown

#### Scenario: A download is started
- **WHEN** the user starts a report download
- **THEN** the actions are disabled while it runs and the file is saved with the job's name

#### Scenario: A download fails
- **WHEN** the request is refused
- **THEN** the error message is shown and the actions become available again

#### Scenario: Keyboard and themes
- **WHEN** the actions are used by keyboard, in light or dark theme, or in a narrow window
- **THEN** they are focusable with a visible focus indicator and remain readable and usable

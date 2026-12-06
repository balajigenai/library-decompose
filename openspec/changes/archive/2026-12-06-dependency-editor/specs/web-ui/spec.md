# Spec Delta

## ADDED Requirements

### Requirement: The Dependencies tab offers a dependency editor
For a job that can be re-run, the Dependencies tab SHALL let the user correct, add and exclude dependencies and save them while starting a re-run.

#### Scenario: Edit from a row
- **WHEN** the user chooses Edit on a listed dependency
- **THEN** the editor opens with a correction pre-filled from that row

#### Scenario: Save and re-run
- **WHEN** the user chooses Save and re-run with valid values
- **THEN** the corrections are saved, the re-run starts and the job page shows progress as for any re-run

#### Scenario: Error
- **WHEN** saving fails
- **THEN** the error is shown and the editor keeps the entered values

#### Scenario: Not re-runnable
- **WHEN** the job cannot be re-run
- **THEN** no editor controls are shown

#### Scenario: Keyboard and themes
- **WHEN** the editor is used by keyboard only, in a narrow window, or in light or dark theme
- **THEN** every control is reachable with a visible focus and its fields have labels

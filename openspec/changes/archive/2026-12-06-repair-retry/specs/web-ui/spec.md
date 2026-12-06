# Spec Delta

## ADDED Requirements

### Requirement: The Validation tab offers a re-run
The Validation tab SHALL offer a re-run action for partially successful and failed jobs and show how the result changed.

#### Scenario: An eligible job
- **WHEN** a partially successful or failed job is shown
- **THEN** the Validation tab shows a "Re-run with repair" action

#### Scenario: A job that is not eligible
- **WHEN** the job is completed, queued, running or cancelled
- **THEN** the action is not shown

#### Scenario: A re-run is started
- **WHEN** the user starts a re-run
- **THEN** the action is disabled while the request runs, the old results are cleared, and progress is shown until the job finishes again

#### Scenario: A re-run is refused
- **WHEN** the request fails
- **THEN** the error message is shown and the previous results stay visible

#### Scenario: Before and after
- **WHEN** a re-run has finished and a previous outcome exists
- **THEN** the tab shows the previous and the new compile error count and status

#### Scenario: Keyboard and themes
- **WHEN** the action is used by keyboard, in light or dark theme, or in a narrow window
- **THEN** it is focusable with a visible focus indicator and remains readable and usable

# quality-loop Specification

## Purpose

Defines how quality results are reported over time.

## Requirements

### Requirement: A trend page shows quality over time
The quality tooling SHALL generate one HTML page from the stored quality runs and the baseline that shows how each measure changed from run to run.

#### Scenario: Several runs exist
- **WHEN** the command is run and the results folder holds several runs
- **THEN** the page shows headline values for the latest run, a line chart per measure over all runs with the baseline as a reference line, a table of every run, and a per-JAR comparison of the latest run with the baseline and the first run

#### Scenario: Few runs exist
- **WHEN** only one run exists
- **THEN** the page shows single points and states how many runs it has, without drawing a trend line

#### Scenario: No runs exist
- **WHEN** the results folder holds no runs
- **THEN** the command writes no page, says that there are no runs, and exits with a non-zero code

### Requirement: Measures without a value are gaps
The page SHALL show a measure that has no value in a run as a gap, never as zero.

#### Scenario: A run did not measure similarity
- **WHEN** a run has no similarity value for any JAR
- **THEN** the similarity chart has a gap at that run and the run table shows a dash

### Requirement: Only comparable runs are compared
The page SHALL compare a run only with an earlier run made with the same options, and SHALL mark runs made with other options.

#### Scenario: A run without repair
- **WHEN** a run was made with repair switched off
- **THEN** it is marked as made with different options, drawn as a hollow point, and not compared with runs made with repair on

### Requirement: Verdicts agree with the regression gate
Verdicts for a JAR SHALL use the same rules and tolerances as the baseline comparison.

#### Scenario: A JAR got worse
- **WHEN** a JAR's compile errors increased compared with the baseline
- **THEN** the per-JAR table marks it as worse with an arrow and the word, not by colour alone

### Requirement: The page is accessible, local and safe
The page SHALL be a single file that needs no network and no scripts, escapes all values, offers a table equivalent for every chart, and follows the viewer's light or dark preference.

#### Scenario: Hostile text in a name
- **WHEN** a JAR name contains markup
- **THEN** it is shown as text and not interpreted

#### Scenario: Colour-blind reader
- **WHEN** a chart or verdict is read without colour
- **THEN** its meaning is still available from the text, the arrow and the table

### Requirement: Trend data stays local
The command SHALL read only local files and SHALL NOT make network calls or upload results.

#### Scenario: Offline
- **WHEN** the command runs without network access
- **THEN** it produces the same page

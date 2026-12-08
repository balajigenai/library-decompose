# download Specification

## Purpose

TBD: Update Purpose after archive

## Requirements

### Requirement: Project download can leave out the reports
The project download SHALL include the `reports/` folder by default and SHALL omit exactly that top-level folder when `reports=false` is requested.

#### Scenario: Excluded
- **WHEN** the owner downloads with reports excluded
- **THEN** the zip has every project file except the top-level `reports/` folder and the audit entry notes it

### Requirement: The UI asks
The job page SHALL offer "Include reports" (selected by default) and "Exclude reports" next to the project download.

## ADDED Requirements
### Requirement: Rename mapping on upload
A mapping uploaded with the JAR SHALL be validated before the job is accepted and applied automatically after a finished job. A failing or conflicting
mapping SHALL be reported in the rename result and SHALL NOT change the job status or the original result.zip.
#### Scenario: Malformed mapping
- WHEN the uploaded mapping is not valid JSON or fails the name checks
- THEN the upload is rejected with `BAD_RENAME_MAPPING`
#### Scenario: Conflict after the job
- WHEN the stored mapping conflicts with the reconstructed sources
- THEN the job stays COMPLETED and the Rename tab shows the conflict

### Requirement: Class rename takes a simple name
A class rename whose new name contains a dot SHALL be a conflict whose message asks for the simple name only.

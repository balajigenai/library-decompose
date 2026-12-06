# rename Specification

## Purpose
TBD: Update Purpose after archive.

## Requirements

### Requirement: Rename plans reject mappings that match nothing
A package rename whose old name matches no class package and no resource folder SHALL be reported as a conflict and prevent apply.

#### Scenario: Mistyped package
- **WHEN** a mapping renames `com.typo` and the project has no such package
- **THEN** the plan is not ok and the conflict names `com.typo`

### Requirement: Case-only path collisions are conflicts
A rename whose destination differs from an existing path only by letter case SHALL be reported as a conflict.

#### Scenario: Class renamed to a name differing only by case from another
- **WHEN** renaming `Foo` to `bar` while `Bar` exists in the same package
- **THEN** the plan reports a letter-case conflict

### Requirement: Risk warnings
Renaming classes that implement Serializable, or JPA entities without @Table, SHALL produce warnings.

#### Scenario: Renaming classes with compatibility risks
- **WHEN** a rename affects a class that implements Serializable or a JPA entity without @Table
- **THEN** the plan includes a warning for the affected class

### Requirement: Retrace list
The plan SHALL list changed packages and every class whose fully qualified name changes. Applying SHALL provide the job owner with a downloadable retrace list containing an `old -> new` entry for each class whose fully qualified name changes.

#### Scenario: Plan identifies renamed packages and classes
- **WHEN** a rename plan changes packages and class fully qualified names
- **THEN** the plan lists each changed package and every affected class

#### Scenario: Retrace list is available after applying
- **WHEN** a rename that changes a class fully qualified name is applied
- **THEN** the job owner can download a retrace list containing its `old -> new` mapping

### Requirement: Rename mapping on upload
A mapping uploaded with the JAR SHALL be validated before the job is accepted and applied automatically after a finished job. A failing or conflicting mapping SHALL be reported in the rename result and SHALL NOT change the job status or the original reconstruction archive.

#### Scenario: Malformed mapping
- **WHEN** the uploaded mapping is not valid JSON or fails the name checks
- **THEN** the upload is rejected with `BAD_RENAME_MAPPING`

#### Scenario: Conflict after the job
- **WHEN** the stored mapping conflicts with the reconstructed sources
- **THEN** the job stays COMPLETED and the Rename tab shows the conflict

### Requirement: Class rename takes a simple name
A class rename whose new name contains a dot SHALL be a conflict whose message asks for the simple name only.

#### Scenario: New name contains a package separator
- **WHEN** a class rename provides a new name containing a dot
- **THEN** the rename result reports a conflict and asks for the simple name only

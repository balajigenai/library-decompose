## ADDED Requirements
### Requirement: Rename plans reject mappings that match nothing
A package rename whose old name matches no class package and no resource folder SHALL be reported as a conflict and prevent apply.
#### Scenario: Mistyped package
- WHEN the mapping renames `com.typo` and the project has no such package
- THEN the plan is not ok and the conflict names `com.typo`

### Requirement: Case-only path collisions are conflicts
#### Scenario: Class renamed to a name differing only by case from another
- WHEN renaming `Foo` to `bar` while `Bar` exists in the same package
- THEN the plan reports a letter-case conflict

### Requirement: Risk warnings
Renaming classes that implement Serializable, or JPA entities without @Table, SHALL produce warnings.

### Requirement: Retrace list
The plan SHALL list changed packages and every class whose fully qualified name changes; applying SHALL write `retrace.txt` with `old -> new` lines,
downloadable for the job owner.

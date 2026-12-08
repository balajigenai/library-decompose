## Decisions
- Reuse `ManagedVersions` (already reads parent chains, properties, dependencyManagement and imported BOMs) and let it look in the supplied poms before the repository.
- Poms are keyed by their coordinates, never by file name, so uploaded names cannot become paths; stored as `pom-N.xml`.
- Only versions and properties are inherited. A parent's own `<dependencies>` are not added, because that would invent dependencies the JAR may not need.
- Order of precedence follows Maven: the dependency's own version, the pom's dependencyManagement, then the parent.
- Failure is visible, not silent: a missing parent is a note in the dependency report.

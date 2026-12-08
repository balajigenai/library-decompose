## 1. Version resolution
- [x] 1.1 `ManagedVersions` supplied poms, properties, index, coordinatesOf; `EmbeddedMetadataReader` parent and own-management fallback (7 new unit tests; 17 pass in the sandbox)
- [ ] 1.2 `DependencyAnalyzer` and pipeline wiring, notes when the parent is missing (written, not compiled here; needs `mvn -B package`; extend DependencyTest)
## 2. Upload
- [ ] 2.1 `JobIntakeService` check and storage, `parentPoms` part in `JobController` (written, not compiled here; add an intake test)
- [x] 2.2 Upload form field (build clean; 85 UI tests pass, 2 new)
## 3. Verification
- [ ] 3.1 Real run with the blueplanet JARs and their parent pom: versions filled, evidence text shows the source, the compile no longer lacks managed versions

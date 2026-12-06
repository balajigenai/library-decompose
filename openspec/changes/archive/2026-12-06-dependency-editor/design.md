# Design

## Context

Automatic analysis produces dependency records (group, artifact, version, type, method, confidence). The resolver then decides, against the approved local repository, whether each can be resolved. The pom generator writes every record with complete coordinates into the shipped pom. Records without coordinates, or with a wrong guess, cannot be fixed by the user today. A re-run starts from the stored JAR and clears the project folder, but files in the job folder outside `project/` survive (the previous-run file already relies on this).

## Goals / Non-Goals

**Goals:** let the owner correct, add or exclude dependencies and have the next run honour it; safe input handling; the editor stays usable by keyboard.

**Non-Goals:** fetching anything, editing JDK entries, other versions of the pipeline.

## Decisions

- A correction is one of two actions. PIN sets group, artifact and version; EXCLUDE removes the dependency from the pom. Each may name the row it replaces by its group and artifact as listed (`replaces`, either part may be empty for an unidentified entry). Without `replaces`, a PIN replaces an existing entry with the same group and artifact, or is added.
- Corrections are stored as `dependency-overrides.json` in the job folder (not in `project/`), as a JSON array. They are applied in the pipeline right after analysis and before the resolver, so the resolver status (RESOLVED, NOT_IN_REPOSITORY and so on) is computed for the corrected entry.
- A pinned entry keeps the type of the entry it replaces (EXTERNAL or NESTED) or is EXTERNAL when added; method `USER_OVERRIDE`, confidence `CONFIRMED`, evidence "Set by the job owner".
- Validation, in plain code: group and artifact match `[A-Za-z0-9_.-]{1,128}`; version matches `[A-Za-z0-9_.+-]{1,64}`; at most 200 corrections; duplicates by group and artifact are rejected; JDK entries cannot be replaced. Anything else is a 400 error naming the first problem. Values reach the pom through the existing XML escaping as well.
- Endpoints: GET returns the saved list (empty when none); PUT replaces the whole list (an empty list clears it). PUT is allowed only for jobs that can be re-run and whose stored JAR exists, as a correction that no run will use is misleading. Both require the owner.
- UI: the Dependencies tab shows an "Edit dependencies" button when the job can be re-run. The editor lists the saved corrections plus a form row per correction (group, artifact, version, action) and an add button. Each non-JDK table row has an "Edit" action that starts a correction pre-filled from that row. "Save and re-run" calls PUT and then the existing re-run; errors keep the editor open with its values.

## Risks / Trade-offs

- A wrong correction can make the pom worse; the editor says so and the previous-run comparison shows the effect.
- A correction names a coordinate only; whether it is available offline still depends on the approved repository, and the editor says that.
- Corrections persist for later re-runs until cleared.

## Migration Plan

No schema change. Jobs without a corrections file behave exactly as before.

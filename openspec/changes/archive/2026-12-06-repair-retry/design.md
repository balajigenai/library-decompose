# Design

## Context

The pipeline runs all stages from the stored original JAR and starts each run from clean `work` and `project` folders. The repair and source-fix stages work on in-memory decompiler output and extracted classes that are not kept after a job finishes, so the repair step cannot be re-run on its own from stored files without rebuilding that state.

## Goals / Non-Goals

**Goals:** let a user retry a weak job without re-uploading; show whether the result improved; keep the queue, stage history, cancellation and audit behaviour that every run already has.

**Non-Goals:** a partial re-run, new repair rules, any change to licence checks or the stored input.

## Decisions

- Re-run means: put the job back in the queue so the existing worker runs the whole pipeline again from the stored JAR, with repair forced on and the repair class limit left to the server cap. This reuses the queue, stage records, cancellation, result storage and failure handling unchanged. The cost is that analysis and decompilation run again.
- Eligibility: only PARTIAL_SUCCESS or FAILED jobs. COMPLETED jobs have nothing to repair; running, queued and cancelled jobs are refused with the common 409 error body. A job whose stored JAR is missing is refused with its own code.
- Resetting the job row: status and stage to QUEUED, progress and processed count to 0, attempt count to 0, cancellation flag cleared, completion time and error message cleared. Job facts such as the file name and the licence basis and approval reference are not touched.
- The previous outcome (status, build status, compile error count, time) is read from the stored validation report and written to a small file in the job folder that the pipeline does not clear. A second re-run overwrites it with the outcome just replaced. A new endpoint returns it, or 404 when there is none.
- The snapshot is written only after the job has been successfully re-queued, and is computed before, so a refused request leaves no trace.
- Audit: a RERUN_REPAIR event is recorded for the caller and job.
- UI: the Validation tab shows the action for eligible jobs, disables it while the request is running, resets the loaded reports and class and dependency lists, and polls until the job finishes again. When the previous outcome exists it shows it next to the new compile error count.

## Risks / Trade-offs

- A re-run repeats analysis and decompilation, so it takes as long as the original run; the output of those stages is the same, so only repair and its dependent results can differ.
- Results are replaced, not kept. If the new run is worse the old output is gone; the retained summary lets the user see that but not restore it.
- A job that failed permanently (for example an invalid archive) fails again; the stage history shows why.

## Migration Plan

No schema change. Deploy backend and UI together; an old UI never calls the new endpoints. Rollback removes the endpoints; a leftover previous-outcome file is ignored.

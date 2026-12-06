# JarReconUi

This project was generated with [Angular CLI](https://github.com/angular/angular-cli) version 18.2.21.

## Development server

Run `ng serve` for a dev server. Navigate to `http://localhost:4200/`. The application will automatically reload if you change any of the source files.

## Code scaffolding

Run `ng generate component component-name` to generate a new component. You can also use `ng generate directive|pipe|service|class|guard|interface|enum|module`.

## Build

Run `ng build` to build the project. The build artifacts will be stored in the `dist/` directory.

## Running unit tests

Run `ng test` to execute the unit tests via [Karma](https://karma-runner.github.io).

## Running end-to-end tests

Run `ng e2e` to execute the end-to-end tests via a platform of your choice. To use this command, you need to first add a package that implements end-to-end testing capabilities.

## List paging (Jobs, Classes, Dependencies)

All three lists use the shared pager: First, Previous, numbered pages, Next, Last, a rows-per-page selector (20, 50 or 100; 20 initially) and a range such as `21–40 of 95`. The navigation buttons are hidden when a list has one page or none; an empty list shows `0 of 0`.

Each list keeps its own state in the address, so reload, Back and Forward restore it. `page` is 1-based and `size` is shown only when it is not 20; both are left out for the first page and the default size.

| List | Address parameters |
| --- | --- |
| Jobs (`#/jobs`) | `page`, `size`, `status`, `q` |
| Job detail | `tab`, then Classes `cpage`, `csize`, `cstatus`, `cq` and Dependencies `dpage`, `dsize` |

The page size you choose is remembered in the browser, separately for Jobs, Classes and Dependencies, and is used when the address has no `size`; a `size` in the address always wins. If the browser blocks storage, lists start at 20. Lists with eight or more pages also show a "Go to page" field: enter a number and press Enter or Go (numbers outside the range go to the first or last page).

Changing a list's page size, status filter or search returns that list to its first page; the other lists are not affected. Search is applied after a short pause and replaces the current history entry. Jobs status and search are applied by the API. The Classes status and class-name filters are applied by the API to the whole job before paging (`status` and `q` on `GET /api/v1/jobs/{id}/classes`), so the range and page count describe the filtered result; the list is ordered by class name and an unsupported status returns 400 `BAD_STATUS`. Dependencies has no filters and its page count is derived from `totalElements` and `size`. If an address points past the last page, the last page is shown and the address is corrected without a new history entry (an empty list uses the first page).

## Re-run with repair

On the Validation tab, a job that ended `PARTIAL_SUCCESS` or `FAILED` shows **Re-run with repair**. It puts the job back in the queue and runs the whole reconstruction again from the JAR already stored for the job (no new upload, licence data unchanged) with repair switched on. Analysis and decompilation run again, so it takes as long as the first run, and the new results replace the old ones. The outcome that was replaced (status, build status, compiler error count) is kept and shown as "Compared with the previous run".

API: `POST /api/v1/jobs/{id}/rerun` (409 `JOB_NOT_RETRYABLE` for other statuses, 409 `INPUT_MISSING` if the stored JAR is gone) and `GET /api/v1/jobs/{id}/previous-run` (404 `NO_PREVIOUS_RUN` if the job was never re-run).

## Job report

Finished jobs show **Report (HTML)** and **Report (JSON)** in the job header. The report is one file built from the results already stored for the job: job facts (including licence basis and approval reference), analysis, decompilation counts, build and validation result with up to 200 compiler errors (the total is always shown), repairs and source fixes (class or file, rule, line and outcome, but never the code before or after), the similarity summary, dependencies, warnings and the previous-run comparison. Sections without a stored result are listed as not available. The HTML file is self-contained: no scripts, no external resources, and it follows the light or dark preference of the viewer. It contains no decompiled source code, but error messages can quote class and method names, so treat it as confidential to the licensed work.

API: `GET /api/v1/jobs/{id}/report?format=html|json` (409 `REPORT_NOT_READY` while the job is running, 400 `BAD_FORMAT` for other formats). Each download is audited as `REPORT_DOWNLOAD`.

## Dependency editor

On the **Dependencies** tab of a job that ended `PARTIAL_SUCCESS` or `FAILED`, **Edit dependencies** opens an editor. **Edit** on a row starts a correction from that dependency; **Add dependency** adds a new one. Each correction either gives a dependency fixed coordinates ("Use these coordinates") or leaves it out of the pom ("Leave out of the pom"). JDK entries cannot be edited.

**Save and re-run** saves the corrections with the job and starts the normal re-run. The run applies them after automatic analysis and before the resolver, marks them `USER_OVERRIDE` / `CONFIRMED` with the evidence "Set by the job owner", and keeps using them for later re-runs until you save an empty list.

Nothing is downloaded: a corrected dependency only resolves when it is already in the approved local repository; otherwise it shows as `NOT_IN_REPOSITORY`.

API: `GET /api/v1/jobs/{id}/dependency-overrides` and `PUT /api/v1/jobs/{id}/dependency-overrides` (a JSON array of `{action: PIN|EXCLUDE, groupId, artifactId, version, replacesGroupId, replacesArtifactId}`; an empty array clears them). Allowed characters: group and artifact `A-Za-z0-9_.-` (up to 128), version `A-Za-z0-9_.+-` (up to 64); at most 200 corrections; errors are 400 `BAD_DEPENDENCY_OVERRIDES`, or 409 `JOB_NOT_RETRYABLE` / `INPUT_MISSING`.

## Further help

To get more help on the Angular CLI use `ng help` or go check out the [Angular CLI Overview and Command Reference](https://angular.dev/tools/cli) page.

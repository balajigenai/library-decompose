# web-ui Specification

## Purpose

Defines reusable, accessible pagination behavior for browsing paged data in the web interface, starting with the Classes tab on a job detail page.

## Requirements

### Requirement: Paginated lists provide compact page navigation
The web interface SHALL provide page-number navigation with first, previous, next, and last controls, and SHALL omit navigation controls when there are zero or one pages.

#### Scenario: All page numbers fit
- **WHEN** a paginated list has between two and seven pages
- **THEN** the pager shows each page number and first, previous, next, and last controls

#### Scenario: Page numbers exceed the compact limit
- **WHEN** a paginated list has more than seven pages
- **THEN** the pager shows a compact selection of page numbers with ellipses wherever page numbers are omitted

#### Scenario: Current page and boundaries are identified
- **WHEN** a paginated list has multiple pages
- **THEN** the current page is identified with `aria-current="page"`, and first/previous and next/last controls are unavailable at their respective boundaries

#### Scenario: Navigation controls are unnecessary
- **WHEN** a paginated list has zero or one page
- **THEN** no page-navigation buttons or numbered page buttons are shown

### Requirement: Page size and page range are communicated
The web interface SHALL let users select 20, 50, or 100 rows per page and show the displayed item range and total count.

#### Scenario: The default size is 20
- **WHEN** the Classes tab first loads
- **THEN** the first request uses size 20 and the selector shows 20

#### Scenario: A full page is displayed
- **WHEN** the current page is page 2 (zero-based), the selected size is 50, and the total is 230
- **THEN** the pager shows the range `101–150 of 230`

#### Scenario: The final page is partial
- **WHEN** the current page is page 4, the selected size is 50, and the total is 230
- **THEN** the pager shows the range `201–230 of 230`

#### Scenario: The list is empty
- **WHEN** the total number of rows is zero
- **THEN** the pager shows `0 of 0` without implying that any row is displayed

### Requirement: Pager changes load the correct first page
The Classes tab SHALL request class data using the selected page, page size, status and class-name search through the class list API, and SHALL return to the first page when page size, status filter or search changes.

#### Scenario: Page size changes
- **WHEN** the user selects a different supported page size on any page
- **THEN** the Classes tab requests the first page (API page index 0) using that size in the existing `size` parameter

#### Scenario: Status filter changes
- **WHEN** the user changes the status filter on any page
- **THEN** the Classes tab requests the first page (API page index 0) using the current page size and the selected status, and shows the filtered result

#### Scenario: Search changes
- **WHEN** the user enters a class-name search and the entry settles
- **THEN** the Classes tab requests the first page using the current page size and the search value, and shows the filtered result

#### Scenario: A page is selected
- **WHEN** the user selects a page number or a first, previous, next, or last control
- **THEN** the Classes tab requests that page using the current page size and the current status and search values

### Requirement: Pager controls remain accessible and usable across themes and widths
Pager controls SHALL be operable by keyboard, expose the current page to assistive technology, remain visibly focused, and remain usable in light and dark themes and narrow windows.

#### Scenario: Keyboard operation
- **WHEN** a user navigates the pager using the keyboard
- **THEN** each available navigation control and the page-size selector can receive visible focus and be operated without a pointer

#### Scenario: Narrow window or dark theme
- **WHEN** the pager is shown in a narrow window or a dark theme
- **THEN** its controls and range remain readable and usable without obscured controls or page content

#### Scenario: Selector shows the active size
- **WHEN** the Classes tab first loads
- **THEN** the rows-per-page selector shows the size used by the request

### Requirement: The Validation tab offers a re-run
The Validation tab SHALL offer a re-run action for partially successful and failed jobs and show how the result changed.

#### Scenario: An eligible job
- **WHEN** a partially successful or failed job is shown
- **THEN** the Validation tab shows a "Re-run with repair" action

#### Scenario: A job that is not eligible
- **WHEN** the job is completed, queued, running or cancelled
- **THEN** the action is not shown

#### Scenario: A re-run is started
- **WHEN** the user starts a re-run
- **THEN** the action is disabled while the request runs, the old results are cleared, and progress is shown until the job finishes again

#### Scenario: A re-run is refused
- **WHEN** the request fails
- **THEN** the error message is shown and the previous results stay visible

#### Scenario: Before and after
- **WHEN** a re-run has finished and a previous outcome exists
- **THEN** the tab shows the previous and the new compile error count and status

#### Scenario: Keyboard and themes
- **WHEN** the action is used by keyboard, in light or dark theme, or in a narrow window
- **THEN** it is focusable with a visible focus indicator and remains readable and usable

### Requirement: The job page offers report downloads
The job page SHALL offer HTML and JSON report downloads for finished jobs.

#### Scenario: A finished job
- **WHEN** a job that has finished is shown
- **THEN** "Report (HTML)" and "Report (JSON)" actions are available

#### Scenario: An unfinished job
- **WHEN** the job is queued or running
- **THEN** the report actions are not shown

#### Scenario: A download is started
- **WHEN** the user starts a report download
- **THEN** the actions are disabled while it runs and the file is saved with the job's name

#### Scenario: A download fails
- **WHEN** the request is refused
- **THEN** the error message is shown and the actions become available again

#### Scenario: Keyboard and themes
- **WHEN** the actions are used by keyboard, in light or dark theme, or in a narrow window
- **THEN** they are focusable with a visible focus indicator and remain readable and usable

### Requirement: The Dependencies tab offers a dependency editor
For a job that can be re-run, the Dependencies tab SHALL let the user correct, add and exclude dependencies and save them while starting a re-run.

#### Scenario: Edit from a row
- **WHEN** the user chooses Edit on a listed dependency
- **THEN** the editor opens with a correction pre-filled from that row

#### Scenario: Save and re-run
- **WHEN** the user chooses Save and re-run with valid values
- **THEN** the corrections are saved, the re-run starts and the job page shows progress as for any re-run

#### Scenario: Error
- **WHEN** saving fails
- **THEN** the error is shown and the editor keeps the entered values

#### Scenario: Not re-runnable
- **WHEN** the job cannot be re-run
- **THEN** no editor controls are shown

#### Scenario: Keyboard and themes
- **WHEN** the editor is used by keyboard only, in a narrow window, or in light or dark theme
- **THEN** every control is reachable with a visible focus and its fields have labels

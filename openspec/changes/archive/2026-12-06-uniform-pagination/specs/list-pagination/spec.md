# Spec Delta

## Purpose

Defines consistent, addressable pagination behavior for every paged list in the web interface.

## ADDED Requirements

### Requirement: Paged lists use consistent controls and sizes
The Jobs, Classes, and Dependencies lists SHALL use the same pager controls and range format, offer page sizes 20, 50, and 100, and initially show 20 items per page.

#### Scenario: A paged list is opened
- **WHEN** the user opens any paged list without a saved page size
- **THEN** it starts with 20 items per page and shows the shared pager controls and range

#### Scenario: A list has no rows
- **WHEN** a paged list has zero rows
- **THEN** the range shows `0 of 0` and no page-navigation buttons are shown

#### Scenario: A list has at most one page
- **WHEN** a paged list has one page or fewer
- **THEN** no page-navigation buttons or numbered page buttons are shown

### Requirement: Each list's state is addressable and independent
The UI SHALL preserve each list's page, size, filters, and search in the address, with independent state for Classes and Dependencies.

#### Scenario: A list is reloaded or revisited
- **WHEN** the user reloads a paged list or returns to it using browser navigation
- **THEN** the same list, page, size, and filter or search state are restored

#### Scenario: Search text changes
- **WHEN** the user types into a paged list's search field
- **THEN** the address reflects the settled search value without adding a browser-history entry for each keystroke

### Requirement: List changes reset that list to its first page
The UI SHALL return a paged list to page 0 when its filter, search value, or page size changes, while preserving that list's existing filter scope.

#### Scenario: A Jobs filter or search changes
- **WHEN** the user changes the Jobs status filter or search value
- **THEN** Jobs returns to page 0 and shows results matching the selected filter and search value

#### Scenario: A Classes filter or search changes
- **WHEN** the user changes the Classes status filter or class-name search value
- **THEN** Classes returns to page 0 and applies the filter to the currently loaded page

#### Scenario: A page size changes
- **WHEN** the user selects a different supported page size
- **THEN** only that list returns to page 0 and shows the selected number of items per page

### Requirement: Invalid page addresses resolve to a valid page
The UI SHALL show the last valid page when the requested page no longer exists and correct the address without adding a browser-history entry.

#### Scenario: The requested page is past the end
- **WHEN** a paged list has rows but the requested page is beyond its last page
- **THEN** the UI shows the last page and updates the address to that page

#### Scenario: The list is empty
- **WHEN** the requested page is invalid and the list has no rows
- **THEN** the UI shows page 0 with the empty range and updates the address to page 0

### Requirement: Pager controls remain accessible and usable
Pager navigation SHALL be keyboard operable, expose the current page to assistive technology, and remain readable and usable in light and dark themes and narrow windows.

#### Scenario: Keyboard navigation
- **WHEN** the user navigates a pager using only the keyboard
- **THEN** available controls and the page-size selector receive visible focus and can be operated

#### Scenario: The current page is announced
- **WHEN** a paged list has multiple pages
- **THEN** the current page is identified with `aria-current="page"` and boundary controls are unavailable

#### Scenario: A pager is shown in a narrow window or dark theme
- **WHEN** the pager is shown in a narrow window or a dark theme
- **THEN** its controls and range remain readable and usable without obscuring page content


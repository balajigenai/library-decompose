# list-pagination Specification

## Purpose

Defines consistent, addressable pagination behavior for every paged list in the web interface.

## Requirements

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
The UI SHALL return a paged list to page 0 when its filter, search value, or page size changes, with each list's filters applied to that list's full contents.

#### Scenario: A Jobs filter or search changes
- **WHEN** the user changes the Jobs status filter or search value
- **THEN** Jobs returns to page 0 and shows results matching the selected filter and search value

#### Scenario: A Classes filter or search changes
- **WHEN** the user changes the Classes status filter or class-name search value
- **THEN** Classes returns to page 0 and shows classes from the whole job that match, with the range and page count describing the filtered result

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

### Requirement: Chosen page size is remembered per list
The UI SHALL remember the page size the user chose on each paged list in the browser and use it when the address does not specify a size.

#### Scenario: A remembered size is used
- **WHEN** the user chose 50 on Classes earlier and opens Classes with no size in the address
- **THEN** Classes shows 50 items per page and the selector shows 50

#### Scenario: The address wins
- **WHEN** the address specifies a supported size
- **THEN** that size is used instead of the remembered one

#### Scenario: Lists are independent
- **WHEN** the user chose 100 on Jobs
- **THEN** Classes and Dependencies are unaffected

#### Scenario: Choosing the default size
- **WHEN** the user chooses 20 after previously choosing 50
- **THEN** 20 is remembered and used on the next visit

#### Scenario: Nothing usable is remembered
- **WHEN** browser storage is unavailable or holds an unsupported value
- **THEN** the list starts at 20 items per page

### Requirement: A page can be entered directly
The pager SHALL offer a field to enter a page number when a list has eight or more pages.

#### Scenario: A valid page is entered
- **WHEN** the user enters 12 in a list of 20 pages and submits
- **THEN** the list shows page 12

#### Scenario: An out-of-range page is entered
- **WHEN** the user enters 0 or a number above the last page and submits
- **THEN** the list shows the first or the last page respectively

#### Scenario: Invalid or unchanged input
- **WHEN** the field is empty, not a whole number, or names the current page
- **THEN** nothing changes

#### Scenario: Few pages
- **WHEN** a list has fewer than eight pages
- **THEN** the field is not shown

#### Scenario: Keyboard use
- **WHEN** the user types a number and presses Enter
- **THEN** the page is entered, and the field has a visible label and focus indicator

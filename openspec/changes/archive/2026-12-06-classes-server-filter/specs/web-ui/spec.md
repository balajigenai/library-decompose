# Spec Delta

## MODIFIED Requirements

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

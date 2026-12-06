# Spec Delta

## ADDED Requirements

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

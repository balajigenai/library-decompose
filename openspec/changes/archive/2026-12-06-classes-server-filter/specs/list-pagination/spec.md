# Spec Delta

## MODIFIED Requirements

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

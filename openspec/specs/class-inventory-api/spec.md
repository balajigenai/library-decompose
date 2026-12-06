# class-inventory-api Specification

## Purpose

Defines how the class list returned for a job is filtered, ordered and paged.

## Requirements

### Requirement: Class list is filtered before paging
The class list for a job SHALL support an optional decompilation status and an optional class-name search, applied to the job's whole inventory before paging, and the reported total, page count and range SHALL describe the filtered result.

#### Scenario: A status filter is applied
- **WHEN** a job has 230 classes of which 45 have status FAILED and the list is requested with status FAILED and size 20
- **THEN** the response contains only FAILED classes, reports a total of 45 and three pages, and page 0 holds 20 of them

#### Scenario: A class-name search is applied
- **WHEN** the list is requested with a search value
- **THEN** only classes whose name contains the value, ignoring case, are returned and counted

#### Scenario: Filters are combined
- **WHEN** both a status and a search value are given
- **THEN** only classes matching both are returned and counted

#### Scenario: No filter is given
- **WHEN** neither a status nor a search value is given
- **THEN** every class of the job is paged as before

#### Scenario: Typed wildcards do not widen a search
- **WHEN** the search value contains percent or underscore characters
- **THEN** those characters are ignored and do not match arbitrary text

### Requirement: Class list order is stable
The class list SHALL be ordered by class name so that paging never repeats or skips a class.

#### Scenario: Consecutive pages
- **WHEN** consecutive pages of the same list are requested
- **THEN** each class appears exactly once and in class-name order

### Requirement: Unsupported status values are rejected
The class list SHALL reject a status that is not SUCCESS, PARTIAL, FAILED or MISSING using the common error body.

#### Scenario: Unknown status
- **WHEN** the list is requested with a status such as BOGUS
- **THEN** the response is 400 with the code BAD_STATUS and a message naming the value

### Requirement: Class list stays scoped to the caller
The class list SHALL only return classes of a job that belongs to the caller, whatever filters are given.

#### Scenario: Another caller's job
- **WHEN** a caller requests the class list of a job owned by someone else
- **THEN** the response is the same not-found error as without filters

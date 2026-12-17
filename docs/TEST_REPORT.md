# Test Report

## 1. Scope

| Item | Value                                                             |
|---|-------------------------------------------------------------------|
| Application | Rental Tracker (console, SQLite)                                  |
| Version / commit | `1.0-SNAPSHOT`                                                      |
| Date of the run | `2026-12-17T12:43:15+02:00`                                       |
| JDK / OS | `21.0.12`/`Windows 10`                                                     |
| Test framework | JUnit Jupiter 5.11.4, Maven Surefire 3.5.2                        |
| Coverage tool | JaCoCo `0.8.12` (version)                                         |
| Test database | real SQLite file in a JUnit `@TempDir` (no mocks of the DB layer) |

## 2. How to reproduce

```
mvn clean test
# report: target/site/jacoco/index.html   (XML for CI: target/site/jacoco/jacoco.xml)
```

## 3. Results

| Metric | Value       |
|---|-------------|
| Test classes | 33          |
| Test methods (`@Test`) | 279         |
| Passed / Failed / Skipped | 279 / 0 / 0 |
| Total time | `15.790 s`  |

## 4. Coverage (from JaCoCo)

JaCoCo counters: *Instructions* = bytecode instructions, *Branches* = `if`/`switch`/ternary/`&&`/`||` outcomes.

### 4.1 Overall

| Instructions | Branches |
|--------------|----------|
| `95` %       | `89` %   |

### 4.2 By package

| Package                                  | Instructions | Branches |
|------------------------------------------|--------------|----------|
| `com.rentaltracker` (Main)               | `88%`        | `81%`    |
| `com.rentaltracker.common`               | `100%`       | `100%`   |
| `com.rentaltracker.domain`               | `97%`        | `n/a`    |
| `com.rentaltracker.infrastracture`       | `92%`        | `90%`    |
| `com.rentaltracker.logging`              | `97%`        | `86%`    |
| `com.rentaltracker.repository`           | `93%`        | `87%`    |
| `com.rentaltracker.repository.exception` | `100%`       | `n/a`    |
| `com.rentaltracker.security`             | `86%`        | `50`     |
| `com.rentaltracker.service`              | `95%`        | `91%`    |
| `com.rentaltracker.transport`            | `98%`        | `96%`    |

## 5. Intentionally uncovered code

| Code | Why it is hard or pointless to cover |
|---|---|
| `Main.main` | Only calls `System.exit(run(args))`; `System.exit` would stop the test JVM. Everything else in `Main` is tested through `Main.run`. |
| `Main.start`: the `db.unavailable` branch (the database was opened, a failure came later) and the generic `RuntimeException` branch | Both need a failure that cannot be provoked without changing production code: opening and the schema succeed, the services are created from fixed code. |
| `ConsoleIo`: the hidden password prompt of a real terminal (`terminalSecretReader`) | `java.io.Console` exists only when the program runs in a real terminal. Everything around it is tested with a fake `secretReader`: the fallback to an ordinary line, the end of input, wiping of the char array. |
| `ConsoleIo.readText` | Not used by the application any more (the console reads names with `prompt`, the limits are checked by the validators). It is tested, but the method is dead code and a candidate for removal. |
| `SqlSupport.generatedKey`: "no key returned" | SQLite always returns a key after a successful `INSERT`. |
| "Row not found right after INSERT" in `UserRepository.create` and `RentalRepository.create` (`RecordNotFoundException`) | The row has just been written in the same transaction; reachable only with a replaced driver. |
| "Not found after the update" (`StorageException`) in `ItemService.changeStatus` and `RentalService.confirmReturn` | Same reason: the row was read a moment earlier in the same transaction. |

## 6. Test inventory
### 6.1 Unit tests (no DB) — 18 classes, 111 tests

| Class | Tests | What it proves |
|---|---|---|
| `ItemStateMachineTest` | 2 | Every `status × action` pair matches the transition table; refusals carry the right message. |
| `UserValidatorTest` | 9 | Username is trimmed, the password is not; blank values; length limits are inclusive; length counts characters, 72-byte bcrypt limit; username is checked before password; the password is hidden in `toString`. |
| `ItemValidatorTest` | 12 | Normalized result; empty / null description; blank name; inclusive limits; negative, too large, missing cost and more than two decimals; the first violation wins; readable messages. |
| `RentalValidatorTest` | 3 | Days 1–365 are accepted, zero and negative and more than 365 are rejected. |
| `CredentialsValidatorTest` | 3 | A short password is accepted at login; blank fields are rejected; the password is hidden in `toString`. |
| `PagingTest` | 6 | `PageRequest` offsets, first/previous/next, `Page` flags and immutability. |
| `ServiceExceptionsTest` | 5 | Message of `InvalidStateTransitionException`, business-error hierarchy, `StorageException` keeps message and cause and is not a business error. |
| `RepositoryExceptionsTest` | 5 | Both constructors of `RepositoryException` and `RecordNotFoundException`; message and cause of every subclass; which subclasses are constraint violations. |
| `InfrastructureExceptionsTest` | 3 | `SampleDataException` (with and without cause), `DatabaseUnavailableException`. |
| `SqlSupportTest` | 4 | Time and money conversion in both directions; invalid time rejected. |
| `SqlSupportPagingTest` | 5 | "One extra row" paging rule (full page / last page / empty); enum ↔ text mapping and unknown value. |
| `SqliteErrorTranslatorTest` | 13 | Every SQLite message maps to the right typed exception; null message; context and cause preserved. |
| `LogFormatterTest` | 6 | A record is formatted exactly as in the requirements; Java levels become `WARN`/`ERROR`; quoting of values; a line break cannot split a record; stack trace only when enabled. |
| `JavaUtilLoggingEventLogTest` | 8 | Records reach the file in the agreed format; levels; exception class and stack trace; the file is appended to; an unavailable file does not stop the program; level filter; unpaired context key; the null log. |
| `SampleDataResourceTest` | 2 | Missing sample-data resource and unreadable resource (`IOException`) are reported (resource replaced with `IsolatedSampleData`). |
| `DatabaseDriverFailureTest` | 3 | With a fake JDBC driver: rejected `PRAGMA` and rejected DDL give `DatabaseUnavailableException` and the connection is closed; normal open works. |
| `ConsoleIoTest` | 22 | `ConsoleIo` over byte arrays (no `System.in/out`): `readChoice`, `readText`, `readCost` (comma, boundaries), `readInt` repeat until the value is valid; the prompt is printed and the line returned as it is; end of input gives `InputClosedException` (also for a last line without a line end); UTF-8 input; an unreadable stream gives `UncheckedIOException`; `readPassword` without a terminal (visible line, spaces kept) and with a terminal (fake secret reader, the char array is wiped, end of input). |
| `ArchitectureTest` | 4 | Layer rules on imports: `transport` does not know `repository`/`infrastracture`, `service` does not know `transport`/`infrastracture`, `repository` does not know `service`/`transport`, `domain`/`common` know no other layer. |

### 6.2 Integration tests (DB) — 13 classes, 122 tests

| Class | Tests | What it proves |
|---|---|---|
| `RepositoryConstraintTest` | 16 | UNIQUE / NOT NULL / CHECK / FOREIGN KEY violations are translated; one active rental per item, new one after a closed one; unreadable time in `users` and `rentals` gives `MappingException`; unreachable database. |
| `ItemRepositoryMappingTest` | 3 | Unreadable `created_at` in `listed_items` gives `MappingException`; the row is not modified. |
| `RepositoryQueryTest` | 14 | Paging queries and order by id / end time, conditional status change, `hasActiveRental`, closing a rental once and never touching history, key generation, `created_at` filled by the DB. |
| `ListingQueryTest` | 8 | Browse query: only available items of other users, with the owner's name; rented / unlisted / own items are not shown; order by id, pages of five, exactly five items have no next page; one listing by id in any status. |
| `RepositoryDatabaseFailureTest` | 5 | Every repository method that opens its own connection translates `SQLException` into `DatabaseAccessException` with the right context and cause. |
| `DatabaseTest` | 10 | Constructor requires a path, schema creation is repeatable, foreign keys on, `created_at` format, commit, rollback on runtime and SQL errors, error translation and unreachable path in `Transactions`. |
| `SampleDataTest` | 3 | Sample data fills all tables, second load is refused, existing owner is kept. |
| `SampleDataScriptTest` | 2 | Comment lines skipped and all statements run; a failing statement gives `SampleDataException` and rolls back the earlier ones. |
| `AuthServiceTest` | 12 | Registration stores a bcrypt hash and never the password; taken name (also ignoring case) is rejected; invalid input never reaches the database; login with the right / wrong password, unknown user (same message), a user without a password; registration and login are logged; neither the password nor the hash is logged. |
| `ItemServiceTest` | 13 | Listing, delist / relist rules (also while rented), ownership, paging, `getById`. |
| `RentalServiceTest` | 22 | Renting for the logged-in user, end date, refusals (own item, missing item, invalid days, already rented, unlisted), rollback when recording fails, the database trigger against renting your own item. Returning: closes the rental and frees the item, the history is kept, a late return is logged, someone else's item / unknown rental / second confirmation are refused without changes, an unlisted item stays unlisted. `activeRentals`: only active rentals of the owner's items, order by end date, empty list, pages of five. |
| `MainTest` | 9 | `Main.run` with a real database file: unknown option (exit code 2, nothing created), start and end of input (exit code 0, schema created, log events in order), the log file next to the database and appended to on the next run, `--sample-data` (before or after the path), a second sample-data load is refused (exit code 1, `db.closed` still logged), an unreachable database (exit code 1, message and reason), a whole session with the real bcrypt hasher. |
| `ServiceStorageFailureTest` | 5 | With the tables dropped, every public service method reports `StorageException` (cause kept); user mistakes stay business errors. |

### 6.3 UI and end-to-end tests — 1 classes, 42 tests

`ConsoleAppTest` runs the real `ConsoleApp` with a real `ConsoleIo` (byte arrays), real services and a real SQLite file. Only the password hasher is replaced (bcrypt is slow and is tested in `AuthServiceTest`); to provoke a failure or a race a service method is overridden in the test. Besides the text on the screen, the tests check the database and the log records.

| Group | Tests | What it proves |
|---|---|---|
| Start menu | 8 | The first screen as in the requirements; registration; a taken name (ignoring case) and a short password are rejected and the start menu returns; login; wrong password and unknown user give the same message and different `auth.failed` reasons in the log; blank username; the typed password is neither printed nor logged. |
| End of input and unexpected failures | 7 | End of input at the start menu, inside an action and at the hidden password prompt ends the program quietly (no `ERROR` record); unexpected exceptions before and inside the main menu and from an unreadable input; a database failure is shown and the program returns to the menu. |
| 1. List an item | 5 | Saved for the logged-in user (cost in cents); whole and decimal costs; non-numeric cost is asked again; a negative cost and a blank name are rejected with `validation.failed entity=Item field=.. reason=..` and nothing is saved. |
| 2. My inventory | 6 | Empty list; only own items with their status; card fields; "-" for an empty description; delist and relist redraw the card; relist is refused while the item is rented. |
| 3. Browse listings | 5 | Empty list; name, cost per day and owner of available items of others only; pages of five with "Next page" / "Previous page" only where they exist; the card of a listing with the owner and "Rent". |
| 4. Renting | 5 | A rental for the logged-in user, status `rented`, `rental.created` logged, the item disappears from the list; zero, negative and too many days are rejected and the card stays; days that are not a number; an item taken by another user meanwhile is refused and the card shows the real status. |
| 5. Confirm a return | 6 | Empty list; the active rentals of my items; confirmation closes the rental and makes the item available; a late return is reported; "Back to list" changes nothing; rentals of other owners' items are not shown; a rental closed meanwhile is reported and the list is reloaded. |

### 6.4 Test support code

| Class | Purpose |
|---|---|
| `TestDb` | Temporary database in `@TempDir` with direct SQL (`execute`, `count`, `text`) for arranging and asserting. |
| `ScriptedConsole` | A real `ConsoleIo` over a predefined input script and a buffer that collects the output; an optional fake secret reader replaces the terminal's hidden password prompt. |
| `RecordingLog` | An `EventLog` that remembers the records so that a test can check which events were logged, with which level and context. |
| `FakeJdbc` | JDBC driver that rejects chosen statements; temporarily replaces the SQLite driver (only in try-with-resources, no parallel tests). |
| `IsolatedSampleData` | Runs `SampleData.load` with a replaced resource through a second class loader, without changing production code. |

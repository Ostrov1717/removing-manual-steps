# Rental Tracker
Command-line application for lending items between users. Several users share one database: everyone has an account (username + password), lists their own items, browses the items of others, rents them for a number of days, and confirms the return of their own items. Data is stored in an SQLite database.

# Features

```
=== Rental tracker ===                 (first screen)
Do you have an account?
1) Log in
2) Register

=== Rental tracker ===                 (main menu, after logging in)
1) List an item        Add an item
2) View my inventory   List items; options to delist/relist within an item's details
3) Browse listings     Available items of other users (name, cost per day, owner); select one to see its card
4) Confirm a return    Active rentals of YOUR items by end date; option to confirm the return within the rental details
5) Exit
```

- Lists are displayed in pages of 5 entries each; "Next page" and "Previous page" options appear only when additional pages exist.
- Nothing about the session is stored: leaving the application logs the user out, the next launch asks for the account again.
- Rental records are never deleted — they serve as a permanent history (tracking who rented what and when).

## Prerequisites
Either Docker (see *Running in Docker*) or:
- **JDK 21 or later**
- **Apache Maven 3.9 or later**
- **Dependencies:** `org.xerial:sqlite-jdbc`, `com.password4j:password4j` (bcrypt), and `org.junit.jupiter:junit-jupiter` for testing.

## Build and run
```
mvn clean package
java -jar target/rentaltracker.jar [database file] [--sample-data]
```

| Argument          | Meaning |
|-------------------|---|
| `[database file]` | path to the SQLite file; defaults to `rental-tracker.db` in the working directory. The file and tables are created upon the first run |
| `--sample-data`   | Load the test data (`src/main/resources/db/sample-data.sql`): 4 users without passwords (liisa, meelis, marili, siim), 14 items (all owned by liisa) and 7 rentals. This only works on an empty database. To reload, delete the database file.|

## Running in Docker

Only Docker is needed: no JDK, no Maven. The image is built in two stages: Maven builds one self-contained jar (the tests run during the build), and only that jar goes into a small JRE image that runs as a non-root user.

```
docker compose run --rm app                  # build (if needed) and start
docker compose run --rm app --sample-data    # the arguments are passed to the application
```

Without Compose (the same settings typed by hand):

```
docker build -t rental-tracker .
docker run -it --rm -v rental-tracker-db:/data -v rental-tracker-logs:/logs rental-tracker
```

`compose.yaml` describes the service `app`: it is built from the `Dockerfile`, gets the keyboard and a terminal, the environment variables below and two named volumes.

| Variable | Meaning | Value in `compose.yaml` |
|---|---|---|
| `DB_PATH` | The SQLite database file. An argument given to the application wins over it. | `/data/rental-tracker.db` (volume `rental-tracker-db`) |
| `LOG_PATH` | The log file. If it is not set, `app.log` is written next to the database. | `/logs/app.log` (volume `rental-tracker-logs`) |
| `TZ` | Time zone in which time is shown (it is stored in UTC). | the `TZ` of your shell or `.env` file, `Europe/Kyiv` if not set |

- `-it` is required: the application reads the keyboard, and the password prompt is hidden only when a terminal is attached.
- **Where the data is.** The database and the log are in the container's `/data` and `/logs`, which are volumes, never a layer of the container. The named volumes `rental-tracker-db` and `rental-tracker-logs` exist independently of containers and images: stopping, `docker compose down`, `--rm`, rebuilding or updating the image does not touch the data. Only `docker compose down -v` (or `docker volume rm`) deletes it. Compose and the `docker run` command above use the same volume names, so they share the data.
- A plain `docker run -it rental-tracker` also works (the image has the same default paths and `VOLUME` instructions create anonymous volumes), but every new container then gets its own empty database. Attach the named volumes to keep the data between containers.
- **Log.** Records are also printed to the terminal; the full log, with stack traces, is in the volume: `docker run --rm -v rental-tracker-logs:/logs --entrypoint cat rental-tracker /logs/app.log`.
- **Backup and reset.** Copy the database: `docker run --rm -v rental-tracker-db:/data -v "$PWD":/backup --entrypoint cp rental-tracker /data/rental-tracker.db /backup/` (the file appears in the current directory; for the log use `rental-tracker-logs`, `/logs/app.log`). Delete all data: `docker volume rm rental-tracker-db rental-tracker-logs` (only when no container uses them).
- **Windows, Git Bash.** Git Bash rewrites arguments that look like Unix paths (`/data/app.log` becomes `C:/Program Files/Git/data/app.log`), and the commands above fail with "No such file". Put `MSYS_NO_PATHCONV=1` in front of the `docker run` command (or write `//data/...`). PowerShell and `cmd` are not affected; there `$PWD` is written `${PWD}` (PowerShell) or `%cd%` (cmd).
- To skip the tests while building: `docker build --build-arg SKIP_TESTS=true -t rental-tracker .`
- `--sample-data` works only on an empty database. The sample users have no password and cannot log in: register your own account.

| File                  | Purpose |
|-----------------------|---|
| `Dockerfile`          | Build stage (Maven, tests, the jar) and run stage (JRE, user `app`, volumes `/data` and `/logs`, default paths, start command). |
| `docker-compose.yaml` | Service `app`, environment variables, the two named volumes. Makes the start a one-liner. |
| `.dockerignore`       | Keeps `.git`, `target`, local `*.db` and `*.log` files out of the build, so they cannot end up in the image and the build cache is not invalidated by them. |

The database file can also be set with the environment variable `DB_PATH` and the log file with `LOG_PATH` (used by the Docker setup below). Order: the argument, then `DB_PATH`, then the default; the log is `LOG_PATH`, or `app.log` next to the database. An empty variable counts as not set.

## Architecture

Five layers, with dependencies flowing only from top to bottom:

```
transport       ConsoleApp, PagedMenu, ConsoleIo     menus, lists, cards, user input
|
service         AuthService, ItemService,            business rules and logic: 
                ListingService,
                RentalService, ItemStateMachine,     input validation, transactions, state machines,
                UserValidator, ItemValidator,        validations of new entities
                RentalValidator,
                CredentialsValidator
|
repository      JDBCRepository and subclasses
                User/Item/RentalRepository,          the only layer that interacts with the database;
                Transactions,                        translates SQLite errors into typed
                SqliteErrorTranslator, SqlSupport    exceptions
|
infrastructure  Database, Schema, SampleData         SQLite connection, schema, test data
|
domain          User, Item, Rental, ItemStatus       entities (used by all layers)
```

`Main` assembles the objects and injects the dependencies (composition root).

## Design Decisions

- **Owner**: The user with the lowest `id`. This user is created upon the first launch, before any other users (tenants). All other entries in the `users` table are tenants.
- **Time**: Stored in UTC as a string in the format `uuuu-MM-dd HH:mm`. The end of a rental period is calculated as the start time plus N calendar days.
- **Money**: Stored as an integer number of hundredths of the currency unit (kopecks/cents); handled as `BigDecimal` within the Java application. Valid cost per day: 0 to 1,000,000 with at most two decimal places.
- **Sample data**: `sample-data.sql` from the assignment lists prices in whole currency units; the copy in `src/main/resources/db/` has them multiplied by 100 to match the storage format above.
- **Validation limits** (`service.Validation`): username up to 50 characters, item name up to 100, description up to 500 (may be empty), rental period 1–365 days. The same limits are enforced in the console prompts and again in the service layer.
- **Rentals**: a rental is recorded for a tenant identified by name; an unknown name creates a new tenant. The owner cannot rent an item to themselves. The database guarantees (partial unique index `ux_rentals_one_active`) that an item never has two active rentals.
- **Item Status**: Managed via a finite state machine (`ItemStateMachine`):

| status | action | new status | 
|---|---|---| 
| available | rent | rented | 
| available | delist | unlisted | 
| rented | return | available | 
| rented | delist | unlisted | 
| unlisted | relist | available | 
| unlisted | return | unlisted | 

### Accounts and passwords
- **Registration** (`AuthService.register`) takes a username and a password. The username is unique **ignoring case** (`Liisa` and `liisa` are the same name): a taken name is rejected with "Username '...' is already taken." (the check is backed by the `UNIQUE` constraint, so it also holds for two simultaneous registrations).
- **Login** (`AuthService.login`) checks the pair. A wrong password and an unknown username give the **same** message, "Invalid username or password.", so the application does not reveal which names exist (the real reason goes to the log only: `auth.failed ... reason=wrong_password`).
- **Storage.** The `users.password_hash` column holds a **bcrypt** hash (`$2b$10$...`, the salt and the cost are inside the string), made by [Password4j](https://github.com/Password4j/password4j) behind the `PasswordHasher` interface (package `security`). The password itself is never stored or logged. Hashing is done before the database transaction starts, because it is deliberately slow.
- **Password rules** (`UserValidator`): not empty, at least *N* characters (config now for 4 ), at most 72 bytes (bcrypt ignores everything after the 72nd byte). Spaces at the edges are kept. The login does not apply the minimum length: an account may be older than the current policy.
- `users.password` is still nullable: users created without a password (the old renter-by-name flow, sample data) cannot log in. It becomes `NOT NULL` when those flows are removed.

**Settings**:

| Variable | Default | Allowed | Meaning |
|---|---------|---|---|
| `RENTAL_TRACKER_MIN_PASSWORD_LENGTH` | 4 | 1..72 | minimum password length at registration |
| `RENTAL_TRACKER_BCRYPT_COST` | 10      | 4..20 | bcrypt cost: each +1 makes hashing twice as slow; already stored hashes keep working after a change |

An invalid value stops the application with exit code 2.

### Browse listings
Menu item 3 shows the items of **other** users that are **available** for rent: your own items and items that are rented or delisted are never shown. A row is `name`, `cost per day` (`8/day`, `5.50/day`) and the owner's username; the list is paged by 5 with Next/Previous/Back. Selecting a row opens the card of the item (the same fields as the card of your own item, plus the owner). If the item is available, the card offers **1) Rent**; otherwise only **Back to list**.

### Renting from a listing

`Rent` asks for the number of days (1-365). The rental is recorded with the **logged-in user as the renter**, the end time is the start plus that many calendar days, and the item becomes `rented` (it disappears from everyone's Browse list). The owner then sees it under *Confirm a return*.

Rules (all checked in `RentalService`):

- the days value is validated by `RentalValidator` first (`days <= 0` and `days > 365` are rejected, nothing is written);
- the item must exist (`not_found`) and the renter must not be its owner (`own_item`) - both are reported as `validation.failed`;
- the item must be `available`; the status is changed with a conditional `UPDATE ... WHERE status = ?`, so two users renting at the same moment cannot both win. The loser sees "was changed meanwhile" and the card is shown again with the actual status;
- if recording the rental fails, the status change is rolled back with it.

The database is the last line of defense: the trigger `trg_rentals_renter_not_owner` rejects a rental whose renter owns the item, and the partial unique index `ux_rentals_one_active` allows only one active rental per item.

Successful rentals are logged as `rental.created | rental_id=.. item_id=.. renter_id=..`.

The rule "what the user may see" is in `ListingService`; the data comes from one `JOIN` query (`ItemRepository.findAvailableListings`, supported by the index `idx_items_status`), so the owner's name does not cost an extra query per row.

With `--sample-data` the sample users (`liisa`, `meelis`, `marili`, `siim`) have no password and cannot log in yet: register a new user to see their items (all 14 sample items belong to `liisa`, 6 of them are available).


### Validation
The rules for a valid `User`, `Item` or `Rental` live in one place per entity: `UserValidator`, `ItemValidator`, `RentalValidator` (interface `Validator<T>`). A service passes the whole input object (`NewUser`, `NewItem`, `NewRental`) to the validator **before** anything reaches the repository; menu handlers do not check fields one by one. The transport layer checks only syntax ("is this a number at all").
On a violated rule the validator throws `ValidationException` with `entity`, `field` and `reason`, which go to the log (`validation.failed entity=Item field=cost reason=negative`). Rejected: empty or whitespace-only required values, a name or description that is too long, a negative or too large cost, a rental period below 1 day or above 365. Rules that need data (the item exists, it is not your own) are business rules and live in the services.


## Database schema

Three tables: `users`, `listed_items`, `rentals`. See [ER DIAGRAM.md](ER%20DIAGRAM.md) (the editable DBML source is in `docs/database/`).

## Handling database failures

The repository intercepts driver errors and throws typed exceptions (`repository.exception`):

```
RepositoryException
|- DatabaseOpenException      DB file cannot be opened
|- RecordNotFoundException    expected a row, but none was found
|- MappingException           failed to map a row to an object
|- DatabaseAccessException    any other DB-related failure
+- ConstraintViolationException
    |- UniqueViolationException
    |- NotNullViolationException
    |- CheckViolationException
    +- ForeignKeyViolationException
```

The repository's exceptions do not leave the service layer. `service.Failures` turns any `RepositoryException` into a single `service.StorageException` (the original exception stays as its cause); mistakes of the user are `BusinessRuleException` (with `ValidationException` and `InvalidStateTransitionException`). `ConsoleApp` therefore imports nothing from `repository` and catches only two types around every menu action:

| Exception | Message shown | Log record |
|---|---|---|
| `ValidationException` | `Cannot do that: ...` | `WARN validation.failed entity=.. field=.. reason=..` |
| `AuthenticationException` | `Cannot do that: Invalid username or password.` (the same text for an unknown name and a wrong password) | `WARN auth.failed reason=unknown_user / wrong_password / no_password` |
| other `BusinessRuleException` | `Cannot do that: ...` (wrong state, not your item, name taken) | `WARN rule.violated` |
| `StorageException` | `Database error: ...` | `ERROR db.query error=database_error` (with the stack trace in the file) |
| any other `RuntimeException` | `Unexpected error. Details are in the log.` | `ERROR unexpected` (with the stack trace in the file) |

After each of them the program returns to the menu where the action started. The end of the input (`NoSuchElementException`, including `InputClosedException`) is not an error: the program prints `Input closed. Bye.` and logs `INFO input.closed`.

`ArchitectureTest` fails the build if `transport` imports `repository` or `infrastracture`, if `service` imports `transport`, and so on.

If the database file cannot be opened, `Database` throws `DatabaseUnavailableException` (infrastructure).

## Logging

Built on `java.util.logging` (part of the JDK, no external libraries) behind the `EventLog` interface (package `logging`).

Each record is one line: `timestamp (UTC) | LEVEL | event | key=value ...`

```
2026-03-15T02:14:08Z | INFO | rental.created | rental_id=42 item_id=7 renter_id=3
2026-03-15T02:14:33Z | WARN | validation.failed | op=item.list reason="Cost per day must be between 0 and 1000000." outcome=menu
2026-03-15T02:14:38Z | ERROR | db.query | op=rental.record error=constraint_violation kind=unique outcome=menu
```

- Records go to the console (stderr, so they do not mix with the menu in stdout) and to the file `app.log` next to the database file. The file is appended to and is written in UTF-8; it also contains stack traces of exceptions.
- Levels and events:
    - `INFO`: key events and lifecycle: `app.started`, `db.opened`, `user.registered`, `user.logged_in`, `item.listed`, `rental.created`, `rental.returned`, `input.closed`, `db.closed`, `app.stopped`.
    - `WARN`: recoverable failures, the operation is rejected and the program returns to the menu: `validation.failed`, `auth.failed`, `rule.violated`.
    - `ERROR`: database errors and unexpected exceptions: `db.query`, `unexpected`, `db.open_failed`, `db.unavailable`, `sample_data.failed`.
- Passwords are never logged (`NewUser` and `Credentials` hide the password in `toString`). An `auth.failed` record does not contain the typed username either, because users sometimes type the password into the username field.
- If `app.log` cannot be opened, the application continues with console logging only and writes a `log.file_unavailable` warning.
- The console level is set by `CONSOLE_LOG_LEVEL` in `Main`.

## Testing

Run all tests:
```
mvn test
```

| Area | Test classes |
|---|---|
| Domain rules and validation, no database | `ItemStateMachineTest`, `UserValidatorTest`, `ItemValidatorTest`, `RentalValidatorTest`, `CredentialsValidatorTest`, `ServiceExceptionsTest`, `PagingTest` |
| Logging | `LogFormatterTest`, `JavaUtilLoggingEventLogTest` |
| Conversions and error translation, no database | `SqlSupportTest`, `SqlSupportPagingTest`, `SqliteErrorTranslatorTest`, `RepositoryExceptionsTest` |
| Repositories and constraints | `RepositoryConstraintTest`, `RepositoryQueryTest`, `ItemRepositoryMappingTest`, `ListingQueryTest`, `RepositoryDatabaseFailureTest` |
| Start-up (`Main.run`: arguments, schema, sample data, log file, exit codes, a whole session) | `MainTest` |
| Infrastructure | `DatabaseTest` (connection, schema, transactions, rollback), `DatabaseDriverFailureTest`, `SampleDataTest`, `SampleDataScriptTest`, `SampleDataResourceTest`, `InfrastructureExceptionsTest` |
| Services | `AuthServiceTest`, `ItemServiceTest`, `RentalServiceTest`, `ServiceStorageFailureTest` (database failure → `StorageException`) |
| Console input/output (byte arrays instead of `System.in/out`) | `ConsoleIoTest` |
| Menus and screens (scripted input, real services and database, exact output and log records) | `ConsoleAppTest` |
| Layer rules | `ArchitectureTest` |

`MainTest` replaces `System.in/out/err` for the time of one test, because `Main` works with the process streams; the tests of the other classes do not touch them.

### Test coverage

Coverage is measured with JaCoCo. After `mvn test` the HTML report is in `target/site/jacoco/index.html`.
The summary of results, coverage by package, and an explanation of the intentionally uncovered code are in [docs/TEST_REPORT.md](docs/TEST_REPORT.md).

## Contributor

Alex
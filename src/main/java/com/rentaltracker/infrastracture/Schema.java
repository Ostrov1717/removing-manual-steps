package com.rentaltracker.infrastracture;

import java.util.List;

final class Schema {
    static final List<String> STATEMENTS = List.of(
            """
            CREATE TABLE IF NOT EXISTS users (
                id         INTEGER PRIMARY KEY AUTOINCREMENT,
                username   TEXT    NOT NULL UNIQUE COLLATE NOCASE,
                password   TEXT,
                created_at TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%d %H:%M', 'now'))
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS listed_items (
                item_id      INTEGER PRIMARY KEY AUTOINCREMENT,
                owner_id     INTEGER NOT NULL REFERENCES users(id),
                item_name    TEXT    NOT NULL,
                description  TEXT    NOT NULL,
                cost_per_day INTEGER NOT NULL,
                status       TEXT    NOT NULL CHECK (status IN ('available', 'rented', 'unlisted')),
                created_at   TEXT    NOT NULL DEFAULT (strftime('%Y-%m-%d %H:%M', 'now'))
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS rentals (
                rental_id   INTEGER PRIMARY KEY AUTOINCREMENT,
                item_id     INTEGER NOT NULL REFERENCES listed_items(item_id),
                renter_id   INTEGER NOT NULL REFERENCES users(id),
                start_time  TEXT    NOT NULL,
                end_time    TEXT    NOT NULL,
                returned_at TEXT,
                status      TEXT    NOT NULL CHECK (status IN ('active', 'closed'))
            )
            """,
            "CREATE INDEX IF NOT EXISTS idx_items_owner ON listed_items(owner_id, status, item_id)",
            "CREATE INDEX IF NOT EXISTS idx_rentals_item ON rentals(item_id, status)",
            // Database-level safeguard: an item cannot have two active rentals simultaneously.
            // There can be any number of closed (historical) rentals.
            "CREATE UNIQUE INDEX IF NOT EXISTS ux_rentals_one_active ON rentals(item_id) WHERE status = 'active'",
            // Database-level safeguard: the renter cannot be the owner of the item. A CHECK constraint cannot look
            // into another table, so a trigger is used (the table does not need an extra owner column).
            // The message starts with "CHECK constraint failed" so that SqliteErrorTranslator maps it to CheckViolationException.
            """
            CREATE TRIGGER IF NOT EXISTS trg_rentals_renter_not_owner
            BEFORE INSERT ON rentals
            WHEN NEW.renter_id = (SELECT owner_id FROM listed_items WHERE item_id = NEW.item_id)
            BEGIN
                SELECT RAISE(ABORT, 'CHECK constraint failed: rentals.renter_id must differ from the owner of the item');
            END
            """
    );

    private Schema() {
    }
}

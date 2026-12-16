package com.rentaltracker.repository;

import com.rentaltracker.repository.exception.*;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;

import java.sql.SQLException;

//Translates SQLException into a typed exception specific to the repository layer.
// The type of violation is determined based on the message provided by SQLite
// Since the driver adds its own prefix to this message,
// search for a substring rather than comparing the entire message.
public final class SqliteErrorTranslator {

    private SqliteErrorTranslator() {
    }

    public static RepositoryException translate(String context, SQLException e) {
        String message = context + ": " + (e.getMessage() == null ? "" : e.getMessage());
        if (!(e instanceof SQLiteException sqlite)) {
            return new DatabaseAccessException(message, e);
        }
        return switch (sqlite.getResultCode()) {
            case SQLITE_CONSTRAINT_UNIQUE, SQLITE_CONSTRAINT_PRIMARYKEY, SQLITE_CONSTRAINT_ROWID ->
                    new UniqueViolationException(message, e);
            case SQLITE_CONSTRAINT_NOTNULL -> new NotNullViolationException(message, e);
            case SQLITE_CONSTRAINT_FOREIGNKEY -> new ForeignKeyViolationException(message, e);
            // A rule enforced by a trigger (RAISE) is a "check" that a CHECK constraint cannot express.
            case SQLITE_CONSTRAINT_CHECK, SQLITE_CONSTRAINT_TRIGGER -> new CheckViolationException(message, e);
            default -> isOpenFailure(sqlite)
                    ? new DatabaseOpenException(message, e)
                    : new DatabaseAccessException(message, e);
        };
    }

    // CANTOPEN has many extended variants (a directory instead of a file, a bad path, ...), so the PRIMARY code is compared.
    private static boolean isOpenFailure(SQLiteException e) {
        int primary = e.getErrorCode();
        return primary == SQLiteErrorCode.SQLITE_CANTOPEN.code || primary == SQLiteErrorCode.SQLITE_NOTADB.code;
    }
}

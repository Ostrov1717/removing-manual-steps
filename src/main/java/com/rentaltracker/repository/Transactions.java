package com.rentaltracker.repository;


import com.rentaltracker.infrastracture.Database;
import com.rentaltracker.infrastracture.DatabaseUnavailableException;
import com.rentaltracker.infrastracture.SqlWork;
import com.rentaltracker.repository.exception.DatabaseOpenException;

import java.sql.SQLException;

//Initiate an operation within a transaction,
// with database errors mapped to typed exceptions.
public class Transactions {

    private final Database database;

    public Transactions(Database database) {
        this.database = database;
    }

    public <T> T run(String description, SqlWork<T> work) {
        try {
            return database.inTransaction(work);
        } catch (DatabaseUnavailableException e) {
            throw new DatabaseOpenException(e.getMessage(), e);
        } catch (SQLException e) {
            throw SqliteErrorTranslator.translate(description, e);
        }
    }
}

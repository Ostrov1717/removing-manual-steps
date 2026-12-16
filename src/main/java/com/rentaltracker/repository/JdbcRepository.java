package com.rentaltracker.repository;


import com.rentaltracker.infrastracture.Database;
import com.rentaltracker.infrastracture.DatabaseUnavailableException;
import com.rentaltracker.repository.exception.DatabaseOpenException;

import java.sql.Connection;

abstract class JdbcRepository {
    private final Database database;

    protected JdbcRepository(Database database){
        this.database = database;
    }

    protected final Connection openConnection() {
        try {
            return database.openConnection();
        } catch (DatabaseUnavailableException e) {
            throw new DatabaseOpenException(e.getMessage(), e);
        }
    }
}

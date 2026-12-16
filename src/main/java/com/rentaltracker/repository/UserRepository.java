package com.rentaltracker.repository;

import com.rentaltracker.domain.User;
import com.rentaltracker.domain.UserAccount;
import com.rentaltracker.infrastracture.Database;
import com.rentaltracker.repository.exception.MappingException;
import com.rentaltracker.repository.exception.RecordNotFoundException;

import java.sql.*;
import java.util.Optional;

public class UserRepository extends JdbcRepository {

    private static final String COLUMNS = "id, username, created_at";

    public UserRepository(Database database) {
        super(database);
    }

    public User create(Connection connection, String username, String passwordHash) throws SQLException {
        String sql = "INSERT INTO users (username, password) VALUES (?,?)";
        try (PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, username);
            ps.setString(2, passwordHash);
            ps.executeUpdate();
            long id = SqlSupport.generatedKey(ps);
            return findById(connection, id) // Re-read the row: `created_at` was set by the database (DEFAULT CURRENT_TIMESTAMP)
                    .orElseThrow(() -> new RecordNotFoundException("User " + id + " not found after insert"));
        }
    }

    // A user without a password (renter-by-name flow): cannot log in.
    public User create(Connection connection, String username) throws SQLException {
        return create(connection, username, null);
    }

    public Optional<User> findByUsername(Connection connection, String username) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM users WHERE username = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    // The only query that reads password_hash: only the login uses it.
    public Optional<UserAccount> findAccountByUsername(String username) {
        String sql = "SELECT " + COLUMNS + ", password FROM users WHERE username = ?";
        try (Connection connection = openConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new UserAccount(map(rs), passwordHash(rs)));
            }
        } catch (SQLException e) {
            throw SqliteErrorTranslator.translate("Cannot read user '" + username + "'", e);
        }
    }

    private String passwordHash(ResultSet rs) {
        try {
            return rs.getString("password");
        } catch (SQLException e) {
            throw new MappingException("Cannot map password_hash of users", e);
        }
    }

    public Optional<User> findFirst() {
        try (Connection connection = openConnection()) {
            return findFirst(connection);
        } catch (SQLException e) {
            throw SqliteErrorTranslator.translate("Cannot read the first user", e);
        }
    }

    public Optional<User> findFirst(Connection connection) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM users ORDER BY id LIMIT 1";
        try (PreparedStatement ps = connection.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? Optional.of(map(rs)) : Optional.empty();
        }
    }

    // The method use an existing connection: it is used by `create` and `findById`
    private Optional<User> findById(Connection connection, long id) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM users WHERE id = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    private User map(ResultSet rs) {
        try {
            return new User(
                    rs.getLong("id"),
                    rs.getString("username"),
                    SqlSupport.fromDbTime(rs.getString("created_at")));
        } catch (SQLException | RuntimeException e) {
            throw new MappingException("Cannot map a row of users to User", e);
        }
    }
}

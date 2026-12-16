package com.rentaltracker.repository;

import com.rentaltracker.common.Page;
import com.rentaltracker.common.PageRequest;
import com.rentaltracker.domain.Rental;
import com.rentaltracker.domain.RentalDetails;
import com.rentaltracker.domain.RentalStatus;
import com.rentaltracker.infrastracture.Database;
import com.rentaltracker.repository.exception.MappingException;
import com.rentaltracker.repository.exception.RecordNotFoundException;

import java.sql.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class RentalRepository extends JdbcRepository{

    private static final String COLUMNS =
            "rental_id, item_id, renter_id, start_time, end_time, returned_at, status";

    public RentalRepository(Database database) {
        super(database);
    }

    public Rental create(Connection connection, long itemId, long renterId,
                         Instant startTime, Instant endTime) throws SQLException {
        String sql = "INSERT INTO rentals (item_id, renter_id, start_time, end_time, status) "
                + "VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, itemId);
            ps.setLong(2, renterId);
            ps.setString(3, SqlSupport.toDbTime(startTime));
            ps.setString(4, SqlSupport.toDbTime(endTime));
            ps.setString(5, SqlSupport.enumToDb(RentalStatus.ACTIVE));
            ps.executeUpdate();
            long id = SqlSupport.generatedKey(ps);
            return findById(connection, id)
                    .orElseThrow(() -> new RecordNotFoundException("Rental " + id + " not found after insert"));
        }
    }

    public Optional<Rental> findById(Connection connection, long id) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM rentals WHERE rental_id = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public boolean hasActiveRental(Connection connection, long itemId) throws SQLException {
        String sql = "SELECT 1 FROM rentals WHERE item_id = ? AND status = ? LIMIT 1";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, itemId);
            ps.setString(2, SqlSupport.enumToDb(RentalStatus.ACTIVE));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    // Closes only the active rental.
    public boolean closeIfActive(Connection connection, long id, Instant returnedAt) throws SQLException {
        String sql = "UPDATE rentals SET returned_at = ?, status = ? WHERE rental_id = ? AND status = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, SqlSupport.toDbTime(returnedAt));
            ps.setString(2, SqlSupport.enumToDb(RentalStatus.CLOSED));
            ps.setLong(3, id);
            ps.setString(4, SqlSupport.enumToDb(RentalStatus.ACTIVE));
            return ps.executeUpdate() > 0;
        }
    }

    // Owner's page for active item rentals
    public Page<RentalDetails> findActiveByOwner(long ownerId, PageRequest request) {
        String sql = """
                SELECT r.rental_id, r.item_id, i.item_name, u.username, r.start_time, r.end_time
                FROM rentals r
                JOIN listed_items i ON i.item_id = r.item_id
                JOIN users u        ON u.id = r.renter_id
                WHERE i.owner_id = ? AND r.status = ?
                ORDER BY r.end_time, r.rental_id
                LIMIT ? OFFSET ?
                """;
        try (Connection connection = openConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, ownerId);
            ps.setString(2, SqlSupport.enumToDb(RentalStatus.ACTIVE));
            ps.setInt(3, PageRequest.PAGE_SIZE + 1);
            ps.setLong(4, request.offset());
            try (ResultSet rs = ps.executeQuery()) {
                List<RentalDetails> rows = new ArrayList<>();
                while (rs.next()) {
                    rows.add(mapDetails(rs));
                }
                return SqlSupport.toPage(rows, request);
            }
        } catch (SQLException e) {
            throw SqliteErrorTranslator.translate("Cannot read active rentals of owner " + ownerId, e);
        }
    }

    private Rental map(ResultSet rs) {
        try {
            String returnedAt = rs.getString("returned_at"); // can be NULL: this is not an error
            return new Rental(
                    rs.getLong("rental_id"),
                    rs.getLong("item_id"),
                    rs.getLong("renter_id"),
                    SqlSupport.fromDbTime(rs.getString("start_time")),
                    SqlSupport.fromDbTime(rs.getString("end_time")),
                    returnedAt == null ? null : SqlSupport.fromDbTime(returnedAt),
                    SqlSupport.enumFromDb(RentalStatus.class, rs.getString("status")));
        } catch (SQLException | RuntimeException e) {
            throw new MappingException("Cannot map a row of rentals to Rental", e);
        }
    }

    private RentalDetails mapDetails(ResultSet rs) {
        try {
            return new RentalDetails(
                    rs.getLong("rental_id"),
                    rs.getLong("item_id"),
                    rs.getString("item_name"),
                    rs.getString("username"),
                    SqlSupport.fromDbTime(rs.getString("start_time")),
                    SqlSupport.fromDbTime(rs.getString("end_time")));
        } catch (SQLException | RuntimeException e) {
            throw new MappingException("Cannot map a row to RentalDetails", e);
        }
    }
}

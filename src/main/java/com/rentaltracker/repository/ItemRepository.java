package com.rentaltracker.repository;

import com.rentaltracker.common.Page;
import com.rentaltracker.common.PageRequest;
import com.rentaltracker.domain.Item;
import com.rentaltracker.domain.ItemStatus;
import com.rentaltracker.domain.Listing;
import com.rentaltracker.infrastracture.Database;
import com.rentaltracker.repository.exception.MappingException;
import com.rentaltracker.repository.exception.RecordNotFoundException;

import java.math.BigDecimal;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class ItemRepository extends JdbcRepository {

    private static final String COLUMNS =
            "item_id, owner_id, item_name, description, cost_per_day, status, created_at";

    private static final String LISTING_SELECT = """
            SELECT i.item_id, i.item_name, i.description, i.cost_per_day, i.status, i.owner_id,
                   u.username AS owner_name, i.created_at
            FROM listed_items i
            JOIN users u ON u.id = i.owner_id
            """;

    public ItemRepository(Database database) {
        super(database);
    }

    public Item create(long ownerId, String name, String description,
                       BigDecimal costPerDay, ItemStatus status) {
        String sql = "INSERT INTO listed_items (owner_id, item_name, description, cost_per_day, status) "
                + "VALUES (?, ?, ?, ?, ?)";
        try (Connection connection = openConnection();
             PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, ownerId);
            ps.setString(2, name);
            ps.setString(3, description);
            ps.setLong(4, SqlSupport.toCents(costPerDay));
            ps.setString(5, SqlSupport.enumToDb(status));
            ps.executeUpdate();
            long id = SqlSupport.generatedKey(ps);
            return findById(connection, id)
                    .orElseThrow(() -> new RecordNotFoundException("Item " + id + " not found after insert"));
        } catch (SQLException e) {
            throw SqliteErrorTranslator.translate("Cannot create item '" + name + "'", e);
        }
    }

    public Optional<Item> findById(long id) {
        try (Connection connection = openConnection()) {
            return findById(connection, id);
        } catch (SQLException e) {
            throw SqliteErrorTranslator.translate("Cannot read item " + id, e);
        }
    }

    public Page<Item> findByOwner(long ownerId, PageRequest request) {
        String sql = "SELECT " + COLUMNS + " FROM listed_items WHERE owner_id = ? "
                + "ORDER BY item_id LIMIT ? OFFSET ?";
        try (Connection connection = openConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, ownerId);
            ps.setInt(2, PageRequest.PAGE_SIZE + 1);
            ps.setLong(3, request.offset());
            try (ResultSet rs = ps.executeQuery()) {
                List<Item> rows = new ArrayList<>();
                while (rs.next()) {
                    rows.add(map(rs));
                }
                return SqlSupport.toPage(rows, request);
            }
        } catch (SQLException e) {
            throw SqliteErrorTranslator.translate("Cannot read items of owner " + ownerId, e);
        }
    }

    public boolean changeStatus(Connection connection, long id, ItemStatus from, ItemStatus to)
            throws SQLException {
        String sql = "UPDATE listed_items SET status = ? WHERE item_id = ? AND status = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, SqlSupport.enumToDb(to));
            ps.setLong(2, id);
            ps.setString(3, SqlSupport.enumToDb(from));
            return ps.executeUpdate() > 0;
        }
    }

    public Optional<Item> findById(Connection connection, long id) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM listed_items WHERE item_id = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public Page<Listing> findAvailableListings(long viewerId, PageRequest request) {
        String sql = LISTING_SELECT + "WHERE i.status = ? AND i.owner_id <> ? ORDER BY i.item_id LIMIT ? OFFSET ?";
        try (Connection connection =openConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, SqlSupport.enumToDb(ItemStatus.AVAILABLE));
            ps.setLong(2, viewerId);
            ps.setInt(3, PageRequest.PAGE_SIZE + 1);
            ps.setLong(4, request.offset());
            try (ResultSet rs = ps.executeQuery()) {
                List<Listing> rows = new ArrayList<>();
                while (rs.next()) {
                    rows.add(mapListing(rs));
                }
                return SqlSupport.toPage(rows, request);
            }
        } catch (SQLException e) {
            throw SqliteErrorTranslator.translate("Cannot read listings", e);
        }
    }

    // One listing in any status (the card shows the current state of the item).
    public Optional<Listing> findListingById(long itemId) {
        String sql = LISTING_SELECT + "WHERE i.item_id = ?";
        try (Connection connection = openConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, itemId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapListing(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw SqliteErrorTranslator.translate("Cannot read listing " + itemId, e);
        }
    }

    private Item map(ResultSet rs) {
        try {
            return new Item(
                    rs.getLong("item_id"),
                    rs.getLong("owner_id"),
                    rs.getString("item_name"),
                    rs.getString("description"),
                    SqlSupport.fromCents(rs.getLong("cost_per_day")),
                    SqlSupport.enumFromDb(ItemStatus.class, rs.getString("status")),
                    SqlSupport.fromDbTime(rs.getString("created_at")));
        } catch (SQLException | RuntimeException e) {
            throw new MappingException("Cannot map a row of listed_items to Item", e);
        }
    }

    private Listing mapListing(ResultSet rs) {
        try {
            return new Listing(
                    rs.getLong("item_id"),
                    rs.getString("item_name"),
                    rs.getString("description"),
                    SqlSupport.fromCents(rs.getLong("cost_per_day")),
                    SqlSupport.enumFromDb(ItemStatus.class, rs.getString("status")),
                    rs.getLong("owner_id"),
                    rs.getString("owner_name"),
                    SqlSupport.fromDbTime(rs.getString("created_at")));
        } catch (SQLException | RuntimeException e) {
            throw new MappingException("Cannot map a row to Listing", e);
        }
    }

    public void updateStatus(long id, ItemStatus status) {
        String sql = "UPDATE listed_items SET status = ? WHERE item_id = ?";
        try (Connection connection = openConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, SqlSupport.enumToDb(status));
            ps.setLong(2, id);
            if (ps.executeUpdate() == 0) {
                throw new RecordNotFoundException("Item " + id + " not found");
            }
        } catch (SQLException e) {
            throw SqliteErrorTranslator.translate("Cannot update status of item " + id, e);
        }
    }
}

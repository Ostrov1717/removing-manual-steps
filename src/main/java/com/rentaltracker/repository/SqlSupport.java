package com.rentaltracker.repository;

import com.rentaltracker.common.Page;
import com.rentaltracker.common.PageRequest;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.List;
import java.util.Locale;

// Conversion of values between Java and the database storage format.
final class SqlSupport {

    private static final DateTimeFormatter TIME_WRITE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm");

    private static final DateTimeFormatter TIME_READ = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd HH:mm")
            .optionalStart().appendPattern(":ss").optionalEnd()
            .parseDefaulting(ChronoField.SECOND_OF_MINUTE, 0)
            .toFormatter();



    // Time: text in the database is in UTC; in Java, it is an `Instant`.
    static String toDbTime(Instant instant) {
        return TIME_WRITE.format(LocalDateTime.ofInstant(instant, ZoneOffset.UTC));
    }

    static Instant fromDbTime(String text) {
        return LocalDateTime.parse(text, TIME_READ).toInstant(ZoneOffset.UTC);
    }

    // Money: stored as whole-number amounts (in the smallest currency unit) in the database,
    // and as `BigDecimal` in Java.
    static long toCents(BigDecimal money) {
        return money.movePointRight(2).longValueExact(); //longValueExact will throw an ArithmeticException if the number of kopecks is a fractional value
    }

    static BigDecimal fromCents(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }

    // Statuses: in the database, lowercase letters ('available'); in Java, an enum (AVAILABLE)
    static String enumToDb(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    static <E extends Enum<E>> E enumFromDb(Class<E> type, String text) {
        return Enum.valueOf(type, text.toUpperCase(Locale.ROOT));
    }

    // The key that the database assigned to the newly inserted row.
    static long generatedKey(PreparedStatement statement) throws SQLException {
        try (ResultSet keys = statement.getGeneratedKeys()) {
            if (keys.next()) {
                return keys.getLong(1);
            }
            throw new SQLException("Database did not return a generated key");
        }
    }

    // Creates a page from a list, reading one extra line beyond the required amount.
    static <T> Page<T> toPage(List<T> rows, PageRequest request) {
        boolean hasNext = rows.size() > PageRequest.PAGE_SIZE;
        List<T> content = hasNext ? rows.subList(0, PageRequest.PAGE_SIZE) : rows;
        return new Page<>(List.copyOf(content), request.page(), hasNext);
    }
}

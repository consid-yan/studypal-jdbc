package com.studypal.infrastructure.persistence.jdbc;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

/** UTC conversion for the schema's DATETIME(6) columns. */
public final class JdbcTimes {
    private JdbcTimes() { }

    public static Instant toMicros(Instant value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
    }

    public static void setInstant(PreparedStatement statement, int index, Instant value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.TIMESTAMP);
        } else {
            statement.setObject(index, LocalDateTime.ofInstant(toMicros(value), ZoneOffset.UTC));
        }
    }

    public static Instant getInstant(ResultSet row, String column) throws SQLException {
        LocalDateTime dateTime = row.getObject(column, LocalDateTime.class);
        return dateTime == null ? null : dateTime.toInstant(ZoneOffset.UTC);
    }
}

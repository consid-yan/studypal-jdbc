package com.studypal.infrastructure.persistence.jdbc;

import com.mysql.cj.exceptions.DataReadException;
import com.studypal.domain.error.DomainException;
import com.studypal.infrastructure.error.InfrastructureErrorCode;
import com.studypal.infrastructure.error.InfrastructureException;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLDataException;
import java.time.DateTimeException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Materializes rows before the adapter closes its statement. */
public final class JdbcResults {
    private JdbcResults() { }

    public static <T> Optional<T> one(PreparedStatement statement, RowMapper<T> mapper) throws SQLException {
        try (ResultSet rows = statement.executeQuery()) {
            return rows.next() ? Optional.of(mapRow(rows, mapper)) : Optional.empty();
        }
    }

    public static <T> List<T> list(PreparedStatement statement, RowMapper<T> mapper) throws SQLException {
        try (ResultSet rows = statement.executeQuery()) {
            List<T> results = new ArrayList<>();
            while (rows.next()) {
                results.add(mapRow(rows, mapper));
            }
            return List.copyOf(results);
        }
    }

    public static boolean exists(PreparedStatement statement) throws SQLException {
        try (ResultSet rows = statement.executeQuery()) {
            return rows.next();
        }
    }

    public static <T> T mapRow(ResultSet rows, RowMapper<T> mapper) throws SQLException {
        try {
            return mapper.map(rows);
        } catch (DomainException | IllegalArgumentException | NullPointerException | DateTimeException failure) {
            throw invalidRow(failure);
        } catch (SQLException failure) {
            // Connector/J also uses its own conversion cause for values such as zero dates.
            if (failure instanceof SQLDataException || failure.getCause() instanceof DataReadException) {
                throw invalidRow(failure);
            }
            throw failure;
        }
    }

    private static InfrastructureException invalidRow(Throwable cause) {
        return new InfrastructureException(InfrastructureErrorCode.DATA_INTEGRITY_FAILURE,
                "Could not map a stored database row.", cause);
    }

    @FunctionalInterface
    public interface RowMapper<T> {
        T map(ResultSet row) throws SQLException;
    }
}

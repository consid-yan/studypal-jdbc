package com.studypal.infrastructure.persistence.jdbc;

import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.infrastructure.error.InfrastructureErrorCode;
import com.studypal.infrastructure.error.InfrastructureException;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider.Statements;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Handles MySQL write results that have an application-level meaning. */
public final class JdbcWrites {
    private static final int DUPLICATE_KEY = 1062;
    private static final int ROW_REFERENCED = 1451;

    private JdbcWrites() { }

    public static void insert(PreparedStatement statement) throws SQLException {
        if (execute(statement) != 1) {
            throw new InfrastructureException(InfrastructureErrorCode.PERSISTENCE_FAILURE,
                    "The insert did not report exactly one inserted row.");
        }
    }

    public static long insertAndGetId(PreparedStatement statement) throws SQLException {
        insert(statement);
        try (ResultSet keys = statement.getGeneratedKeys()) {
            if (keys.next()) {
                long id = keys.getLong(1);
                if (id > 0 && !keys.next()) {
                    return id;
                }
            }
        }
        throw new InfrastructureException(InfrastructureErrorCode.PERSISTENCE_FAILURE,
                "The insert did not return exactly one positive generated ID.");
    }

    public static void update(PreparedStatement statement, Statements statements, String lockTargetSql, long id)
            throws SQLException {
        if (execute(statement) != 0) {
            return;
        }
        // Connector/J can report changed rows. Lock and retry if a target currently exists.
        try (PreparedStatement target = statements.prepareStatement(lockTargetSql)) {
            target.setLong(1, id);
            if (!JdbcResults.exists(target)) {
                throw new ApplicationException(ApplicationErrorCode.RESOURCE_NOT_FOUND,
                        "The resource to update does not exist.");
            }
        }
        execute(statement);
    }

    public static boolean deleteUnreferenced(PreparedStatement statement) throws SQLException {
        try {
            return statement.executeUpdate() != 0;
        } catch (SQLException failure) {
            if (failure.getErrorCode() == ROW_REFERENCED) {
                throw new ApplicationException(ApplicationErrorCode.CONFLICT,
                        "The resource is still referenced.");
            }
            throw failure;
        }
    }

    private static int execute(PreparedStatement statement) throws SQLException {
        try {
            return statement.executeUpdate();
        } catch (SQLException failure) {
            if (failure.getErrorCode() == DUPLICATE_KEY) {
                // The server's duplicate-key message contains the rejected value.
                throw new ApplicationException(ApplicationErrorCode.DUPLICATE_RESOURCE,
                        "A resource with the same unique key already exists.");
            }
            throw failure;
        }
    }
}

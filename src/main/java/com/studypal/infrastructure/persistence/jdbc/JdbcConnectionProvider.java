package com.studypal.infrastructure.persistence.jdbc;

import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.LockMode;
import com.studypal.infrastructure.error.InfrastructureErrorCode;
import com.studypal.infrastructure.error.InfrastructureException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Provides synchronous access to statements. The caller owns each statement and its results. */
public final class JdbcConnectionProvider {
    private final DataSource dataSource;
    private final Supplier<Connection> currentConnection;
    private final Consumer<Throwable> markRollbackOnly;

    /** Used by the transaction manager to wire its provider to the same data source and context. */
    public JdbcConnectionProvider(DataSource dataSource, Supplier<Connection> currentConnection,
                                  Consumer<Throwable> markRollbackOnly) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
        this.currentConnection = Objects.requireNonNull(currentConnection, "currentConnection");
        this.markRollbackOnly = Objects.requireNonNull(markRollbackOnly, "markRollbackOnly");
    }

    public <T> T read(Operation<T> operation) {
        Objects.requireNonNull(operation, "operation");
        Connection connection = currentConnection.get();
        if (connection != null) {
            return execute(connection, operation, false);
        }

        try (Connection temporary = openReadConnection()) {
            return execute(temporary, operation, false);
        } catch (SQLException failure) {
            throw persistenceFailure(new InfrastructureException(InfrastructureErrorCode.PERSISTENCE_FAILURE,
                    "Could not close the database read connection.", failure));
        }
    }

    public <T> T write(Operation<T> operation) {
        Objects.requireNonNull(operation, "operation");
        Connection connection = currentConnection.get();
        if (connection == null) {
            throw new IllegalStateException("An active transaction is required for this JDBC operation.");
        }
        return execute(connection, operation, true);
    }

    public <T> T lockingRead(LockMode mode, LockingOperation<T> operation) {
        return write(statements -> {
            Objects.requireNonNull(operation, "operation");
            String clause = switch (mode) {
                case SHARED -> "FOR SHARE";
                case EXCLUSIVE -> "FOR UPDATE";
            };
            return operation.execute(statements, clause);
        });
    }

    private Connection openReadConnection() {
        try {
            return Objects.requireNonNull(dataSource.getConnection());
        } catch (SQLException | RuntimeException failure) {
            throw persistenceFailure(new InfrastructureException(InfrastructureErrorCode.DATABASE_UNAVAILABLE,
                    "Could not open the database read connection.", failure));
        }
    }

    private <T> T execute(Connection connection, Operation<T> operation, boolean transactionRequired) {
        try {
            return operation.execute(new Statements(connection));
        } catch (SQLException failure) {
            throw failOperation(new InfrastructureException(InfrastructureErrorCode.PERSISTENCE_FAILURE,
                    "Could not execute the JDBC operation.", failure));
        } catch (InfrastructureException failure) {
            throw failOperation(failure);
        } catch (RuntimeException | Error failure) {
            if (transactionRequired || failure instanceof ApplicationException applicationFailure
                    && applicationFailure.code() == ApplicationErrorCode.PERSISTENCE_FAILURE) {
                markRollbackOnly.accept(failure);
            }
            throw failure;
        }
    }

    private ApplicationException failOperation(InfrastructureException failure) {
        ApplicationException translated = persistenceFailure(failure);
        markRollbackOnly.accept(translated);
        return translated;
    }

    private static ApplicationException persistenceFailure(InfrastructureException cause) {
        return new ApplicationException(ApplicationErrorCode.PERSISTENCE_FAILURE, "Database operation failed.", cause);
    }

    @FunctionalInterface
    public interface Operation<T> {
        T execute(Statements statements) throws SQLException;
    }

    @FunctionalInterface
    public interface LockingOperation<T> {
        T execute(Statements statements, String lockClause) throws SQLException;
    }

    /** Statement creation is available for the duration of the operation. */
    public static final class Statements {
        private final Connection connection;

        private Statements(Connection connection) {
            this.connection = connection;
        }

        public PreparedStatement prepareStatement(String sql) throws SQLException {
            return connection.prepareStatement(sql);
        }

        public PreparedStatement prepareInsert(String sql) throws SQLException {
            return connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
        }
    }
}

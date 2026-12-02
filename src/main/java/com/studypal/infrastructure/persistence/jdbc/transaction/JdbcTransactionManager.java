package com.studypal.infrastructure.persistence.jdbc.transaction;

import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.TransactionManager;
import com.studypal.infrastructure.error.InfrastructureErrorCode;
import com.studypal.infrastructure.error.InfrastructureException;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import java.util.function.Supplier;

public final class JdbcTransactionManager implements TransactionManager {
    private final DataSource dataSource;
    private final ThreadLocal<TransactionContext> current = new ThreadLocal<>();
    private final JdbcConnectionProvider connectionProvider;

    public JdbcTransactionManager(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
        this.connectionProvider = new JdbcConnectionProvider(dataSource, this::currentConnection, this::markRollbackOnly);
    }

    public JdbcConnectionProvider connectionProvider() {
        return connectionProvider;
    }

    @Override
    public void requireNoTransaction() {
        if (currentContext() != null) {
            throw new IllegalStateException("This operation must start outside a database transaction.");
        }
    }

    @Override
    public <T> T inTransaction(Supplier<T> operation) {
        TransactionContext existing = currentContext();
        if (existing != null) {
            try {
                return operation.get();
            } catch (RuntimeException | Error failure) {
                existing.markRollbackOnly(failure);
                throw failure;
            }
        }
        Objects.requireNonNull(operation, "operation");

        Connection connection = openConnection();
        ConnectionSettings settings = new ConnectionSettings(connection);
        Throwable primary = null;
        boolean committed = false;
        boolean restoreSettings = true;
        try {
            settings.begin();
            TransactionContext context = new TransactionContext(connection);
            current.set(context);
            T result = operation.get();
            if (context.rollbackCause != null) {
                throw new ApplicationException(ApplicationErrorCode.PERSISTENCE_FAILURE,
                        "Database transaction was marked rollback-only.", context.rollbackCause);
            }
            try {
                connection.commit();
            } catch (SQLException | RuntimeException failure) {
                throw persistenceFailure("Database commit failed and the transaction outcome is uncertain.", failure);
            }
            committed = true;
            return result;
        } catch (RuntimeException | Error failure) {
            primary = failure;
            if (settings.rollbackRequired) {
                restoreSettings = rollBack(connection, failure);
            }
            throw failure;
        } finally {
            current.remove();
            String outcome = committed
                    ? "Database transaction committed, but connection cleanup failed."
                    : "Database transaction connection cleanup failed.";
            Throwable failure = primary;
            if (restoreSettings) {
                failure = settings.restore(failure, outcome);
            }
            failure = cleanUp(failure, outcome, "Could not close the database transaction connection.",
                    connection::close);
            if (primary == null && failure != null) {
                if (failure instanceof Error error) {
                    throw error;
                }
                throw (ApplicationException) failure;
            }
        }
    }

    private TransactionContext currentContext() {
        TransactionContext context = current.get();
        if (context == null) {
            current.remove();
        }
        return context;
    }

    private Connection currentConnection() {
        TransactionContext context = currentContext();
        return context == null ? null : context.connection;
    }

    private void markRollbackOnly(Throwable failure) {
        TransactionContext context = currentContext();
        if (context != null) {
            context.markRollbackOnly(failure);
        }
    }

    private Connection openConnection() {
        try {
            return Objects.requireNonNull(dataSource.getConnection());
        } catch (SQLException | RuntimeException failure) {
            throw new ApplicationException(ApplicationErrorCode.PERSISTENCE_FAILURE,
                    "Could not begin the database transaction.",
                    new InfrastructureException(InfrastructureErrorCode.DATABASE_UNAVAILABLE,
                            "Could not open the database transaction connection.", failure));
        }
    }

    private static boolean rollBack(Connection connection, Throwable primary) {
        try {
            connection.rollback();
            return true;
        } catch (SQLException | RuntimeException | Error failure) {
            suppress(primary, "Database rollback failed and the transaction outcome is uncertain.", failure);
            // Restoring auto-commit can commit pending work if rollback failed.
            return false;
        }
    }

    private static Throwable cleanUp(Throwable primary, String outcome, String action, SqlAction cleanup) {
        try {
            cleanup.run();
            return primary;
        } catch (SQLException | RuntimeException | Error failure) {
            if (primary != null) {
                suppress(primary, action, failure);
                return primary;
            }
            return failure instanceof Error ? failure : persistenceFailure(outcome, action, failure);
        }
    }

    private static void suppress(Throwable primary, String message, Throwable failure) {
        if (failure != primary) {
            primary.addSuppressed(new InfrastructureException(InfrastructureErrorCode.PERSISTENCE_FAILURE,
                    message, failure));
        }
    }

    private static ApplicationException persistenceFailure(String message, Throwable cause) {
        return persistenceFailure(message, message, cause);
    }

    private static ApplicationException persistenceFailure(String message, String detail, Throwable cause) {
        return new ApplicationException(ApplicationErrorCode.PERSISTENCE_FAILURE, message,
                new InfrastructureException(InfrastructureErrorCode.PERSISTENCE_FAILURE, detail, cause));
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws SQLException;
    }

    private static final class TransactionContext {
        private final Connection connection;
        private Throwable rollbackCause;

        private TransactionContext(Connection connection) {
            this.connection = connection;
        }

        private void markRollbackOnly(Throwable cause) {
            if (rollbackCause == null) {
                rollbackCause = cause;
            }
        }
    }

    private static final class ConnectionSettings {
        private final Connection connection;
        private int isolation;
        private boolean isolationChangeAttempted;
        private boolean autoCommitChangeAttempted;
        private boolean rollbackRequired;

        private ConnectionSettings(Connection connection) {
            this.connection = connection;
        }

        private void begin() {
            try {
                isolation = connection.getTransactionIsolation();
                boolean autoCommit = connection.getAutoCommit();
                if (isolation != Connection.TRANSACTION_READ_COMMITTED) {
                    isolationChangeAttempted = true;
                    connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
                }
                rollbackRequired = true;
                if (autoCommit) {
                    autoCommitChangeAttempted = true;
                    connection.setAutoCommit(false);
                }
            } catch (SQLException | RuntimeException failure) {
                throw persistenceFailure("Could not initialize the database transaction.", failure);
            }
        }

        private Throwable restore(Throwable failure, String outcome) {
            if (autoCommitChangeAttempted) {
                failure = cleanUp(failure, outcome, "Could not restore database auto-commit.",
                        () -> connection.setAutoCommit(true));
            }
            if (isolationChangeAttempted) {
                failure = cleanUp(failure, outcome, "Could not restore database isolation.",
                        () -> connection.setTransactionIsolation(isolation));
            }
            return failure;
        }
    }
}

package com.studypal;

import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.LockMode;
import com.studypal.infrastructure.config.DatabaseConfig;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.transaction.JdbcTransactionManager;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.JdbcTransactionChecks.expect;

/** Integration checks for a disposable MySQL database selected through DatabaseConfig. */
public final class JdbcMySqlChecks {
    private static final long TIMEOUT_SECONDS = 10;

    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !args[0].equals("--isolated-mysql")) {
            throw new IllegalArgumentException("Select a disposable MySQL database and pass --isolated-mysql.");
        }
        DataSource source = DatabaseConfig.dataSource();
        try (Fixture fixture = new Fixture(source)) {
            check(fixture.jdbc.read(statements -> stringValue(statements, "SELECT @@session.time_zone")).equals("+00:00"),
                    "Temporary read session should use UTC");
            fixture.manager.inTransaction(() -> {
                check(fixture.jdbc.read(statements -> stringValue(statements, "SELECT @@session.time_zone")).equals("+00:00"),
                        "Managed session should use UTC");
                check(fixture.jdbc.read(statements -> stringValue(statements, "SELECT @@transaction_isolation"))
                        .equals("READ-COMMITTED"), "Managed session should use READ COMMITTED");
            });
            fixture.nestedWrites();
            ExecutorService workers = Executors.newSingleThreadExecutor();
            try {
                fixture.readCommitted(workers);
                fixture.rowLocks(workers, false);
                fixture.rowLocks(workers, true);
            } finally {
                workers.shutdownNow();
                check(workers.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS), "Worker did not stop");
            }
        }
        System.out.println("Passed isolated MySQL transaction and concurrency checks.");
    }

    private static String stringValue(JdbcConnectionProvider.Statements statements, String sql) throws SQLException {
        try (PreparedStatement statement = statements.prepareStatement(sql);
             ResultSet row = statement.executeQuery()) {
            check(row.next(), "Expected one result");
            return row.getString(1);
        }
    }

    private static void await(CountDownLatch gate) {
        try {
            check(gate.await(TIMEOUT_SECONDS, TimeUnit.SECONDS), "Timed out waiting for the other transaction");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Transaction worker was interrupted", failure);
        }
    }

    private static final class Fixture implements AutoCloseable {
        private final String table = "jdbc_check_" + UUID.randomUUID().toString().replace("-", "");
        private final DataSource source;
        private final JdbcTransactionManager manager;
        private final JdbcConnectionProvider jdbc;

        private Fixture(DataSource source) throws SQLException {
            this.source = source;
            manager = new JdbcTransactionManager(source);
            jdbc = manager.connectionProvider();
            try (Connection connection = source.getConnection(); Statement statement = connection.createStatement()) {
                statement.executeUpdate("CREATE TABLE " + table + " (id BIGINT PRIMARY KEY, "
                        + "test_value INT NOT NULL) ENGINE=InnoDB");
            }
        }

        private void nestedWrites() {
            manager.inTransaction(() -> {
                insert(1, 0);
                manager.inTransaction(() -> insert(2, 0));
                check(rowCount() == 2, "Transaction should read its own writes");
            });
            check(rowCount() == 2, "Successful nested writes should commit with the outer transaction");

            IllegalStateException abort = new IllegalStateException("Rollback requested by the fixture");
            check(expect(IllegalStateException.class, () -> manager.inTransaction(() -> {
                manager.inTransaction(() -> insert(3, 0));
                throw abort;
            })) == abort, "Outer failure should propagate");
            check(rowCount() == 2, "An outer failure should roll back successful nested writes");

            ApplicationException failed = expect(ApplicationException.class, () -> manager.inTransaction(() -> {
                insert(3, 0);
                check(expect(IllegalStateException.class, () -> manager.inTransaction(() -> {
                    insert(4, 0);
                    throw abort;
                })) == abort, "The nested failure should reach the outer callback");
                insert(5, 0);
            }));
            check(failed.code() == ApplicationErrorCode.PERSISTENCE_FAILURE && failed.getCause() == abort,
                    "Caught nested failure should report rollback-only with its cause");
            check(rowCount() == 2, "Writes before, inside and after the nested failure should all roll back");
        }

        private void readCommitted(ExecutorService workers) throws Exception {
            CountDownLatch updated = new CountDownLatch(1);
            CountDownLatch mayCommit = new CountDownLatch(1);
            long[] writerConnectionId = new long[1];
            Future<?> writer = workers.submit(() -> manager.inTransaction(() -> {
                writerConnectionId[0] = connectionId();
                jdbc.write(statements -> {
                    try (PreparedStatement statement = statements.prepareStatement(
                            "UPDATE " + table + " SET test_value = 7 WHERE id = 1")) {
                        check(statement.executeUpdate() == 1, "Expected one modified row");
                    }
                    return null;
                });
                updated.countDown();
                await(mayCommit);
            }));
            try {
                await(updated);
                manager.inTransaction(() -> {
                    check(writerConnectionId[0] != connectionId(), "Parallel transactions need distinct sessions");
                    check(readValue() == 0, "Reader should not observe the uncommitted update");
                    mayCommit.countDown();
                    waitFor(writer);
                    check(readValue() == 7, "Next statement should observe the newly committed value");
                });
            } finally {
                mayCommit.countDown();
            }
        }

        private void rowLocks(ExecutorService workers, boolean rollBack) throws Exception {
            CountDownLatch locked = new CountDownLatch(1);
            CountDownLatch mayFinish = new CountDownLatch(1);
            IllegalStateException abort = new IllegalStateException("Roll back shared lock.");
            Future<?> holder = workers.submit(() -> {
                Runnable hold = () -> manager.inTransaction(() -> {
                    lock(LockMode.SHARED, " NOWAIT");
                    locked.countDown();
                    await(mayFinish);
                    if (rollBack) {
                        throw abort;
                    }
                });
                if (rollBack) {
                    check(expect(IllegalStateException.class, hold) == abort, "Lock holder should roll back");
                } else {
                    hold.run();
                }
            });
            try {
                await(locked);
                manager.inTransaction(() -> lock(LockMode.SHARED, " NOWAIT"));
                ApplicationException timeout = expect(ApplicationException.class, () -> manager.inTransaction(() -> {
                    jdbc.write(statements -> {
                        try (PreparedStatement statement = statements.prepareStatement(
                                "SET SESSION innodb_lock_wait_timeout = 1")) {
                            statement.execute();
                        }
                        return null;
                    });
                    lock(LockMode.EXCLUSIVE, "");
                }));
                check(timeout.code() == ApplicationErrorCode.PERSISTENCE_FAILURE
                                && timeout.getCause().getCause() instanceof SQLException sql
                                && sql.getErrorCode() == 1205,
                        "Exclusive lock should time out while another session holds a shared lock");
            } finally {
                mayFinish.countDown();
            }
            holder.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            manager.inTransaction(() -> lock(LockMode.EXCLUSIVE, " NOWAIT"));
        }

        private static void waitFor(Future<?> worker) {
            try {
                worker.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted while waiting for transaction completion", failure);
            } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException failure) {
                throw new AssertionError("Concurrent transaction did not complete successfully", failure);
            }
        }

        private long connectionId() {
            return jdbc.read(statements -> Long.parseLong(stringValue(statements, "SELECT CONNECTION_ID()")));
        }

        private int rowCount() {
            return jdbc.read(statements -> Integer.parseInt(stringValue(statements, "SELECT COUNT(*) FROM " + table)));
        }

        private int readValue() {
            return jdbc.read(statements -> Integer.parseInt(
                    stringValue(statements, "SELECT test_value FROM " + table + " WHERE id = 1")));
        }

        private void insert(long id, int value) {
            jdbc.write(statements -> {
                try (PreparedStatement statement = statements.prepareStatement(
                        "INSERT INTO " + table + " (id, test_value) VALUES (?, ?)")) {
                    statement.setLong(1, id);
                    statement.setInt(2, value);
                    check(statement.executeUpdate() == 1, "Expected one inserted row");
                }
                return null;
            });
        }

        private void lock(LockMode mode, String suffix) {
            jdbc.lockingRead(mode, (statements, clause) ->
                    stringValue(statements, "SELECT id FROM " + table + " WHERE id = 1 " + clause + suffix));
        }

        @Override
        public void close() throws SQLException {
            try (Connection connection = source.getConnection(); Statement statement = connection.createStatement()) {
                statement.executeUpdate("DROP TABLE " + table);
            }
        }
    }
}

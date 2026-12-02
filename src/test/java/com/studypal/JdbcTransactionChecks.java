package com.studypal;

import com.mysql.cj.jdbc.MysqlDataSource;
import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.LockMode;
import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.infrastructure.config.DatabaseConfig;
import com.studypal.infrastructure.error.InfrastructureErrorCode;
import com.studypal.infrastructure.error.InfrastructureException;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.major.JdbcMajorRepository;
import com.studypal.infrastructure.persistence.jdbc.transaction.JdbcTransactionManager;

import javax.sql.DataSource;
import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class JdbcTransactionChecks {
    public static void main(String[] args) throws IOException {
        configuration();
        connectionOwnership();
        nestedTransactions();
        operationFailures();
        failuresAfterRepositoryInsert();
        acquisitionAndInitializationFailures();
        completionFailures();
        System.out.println("Passed JDBC transaction checks.");
    }

    private static void configuration() throws IOException {
        Path localFile = Files.createTempFile("studypal-jdbc-config-", ".properties");
        String[] properties = {"studypal.config", "studypal.db.url", "studypal.db.user"};
        Map<String, String> original = new HashMap<>();
        for (String property : properties) {
            original.put(property, System.getProperty(property));
        }
        try {
            Files.writeString(localFile, """
                    studypal.db.url=jdbc:mysql://localhost/file_database
                    studypal.db.user=file_user
                    """);
            System.setProperty("studypal.config", localFile.toString());
            System.clearProperty("studypal.db.url");
            System.clearProperty("studypal.db.user");
            if (System.getenv("STUDYPAL_DB_URL") == null && System.getenv("STUDYPAL_DB_USER") == null) {
                MysqlDataSource source = (MysqlDataSource) DatabaseConfig.dataSource();
                check(source.getURL().contains("/file_database?"), "Local URL should be used");
                check(source.getUser().equals("file_user"), "Local user should be used");
                Files.writeString(localFile, "");
                expectConfigFailure();
            }
            System.setProperty("studypal.db.user", "property_user");
            System.setProperty("studypal.db.url", "jdbc:mysql://localhost/property_database?"
                    + "serverTimezone=Asia/Shanghai&forceConnectionTimeZoneToSession=false&autoReconnect=true");
            MysqlDataSource source = (MysqlDataSource) DatabaseConfig.dataSource();
            check(source.getURL().contains("/property_database?"), "JVM URL should take precedence");
            check(source.getUser().equals("property_user"), "JVM user should take precedence");
            check(source.getURL().contains("connectionTimeZone=%2B00%3A00"), "UTC offset should be explicit");
            check(source.getURL().contains("forceConnectionTimeZoneToSession=true"), "Server session should use UTC");
            check(source.getURL().contains("autoReconnect=false"), "Reconnecting could silently lose the transaction");
            check(!source.getURL().contains("Asia/Shanghai"), "Legacy time zone should be overridden");

            System.setProperty("studypal.db.url", "jdbc:mysql://localhost:70000/db?password=private-marker");
            InfrastructureException invalid = expectConfigFailure();
            check(!invalid.toString().contains("private-marker") && invalid.getCause() == null,
                    "Invalid configuration must omit driver diagnostics with credentials");
            System.setProperty("studypal.db.url", "jdbc:mysql://localhost/db?connectTimeout=invalid");
            expectConfigFailure();
            System.setProperty("studypal.db.url", "jdbc:other://localhost/db");
            expectConfigFailure();
        } finally {
            original.forEach((key, value) -> {
                if (value == null) {
                    System.clearProperty(key);
                } else {
                    System.setProperty(key, value);
                }
            });
            Files.delete(localFile);
        }
    }

    private static InfrastructureException expectConfigFailure() {
        InfrastructureException failure = expect(InfrastructureException.class, DatabaseConfig::dataSource);
        check(failure.code() == InfrastructureErrorCode.CONFIGURATION_FAILURE, "Expected configuration failure");
        return failure;
    }

    private static void connectionOwnership() {
        Fixture fixture = new Fixture();
        Connection used = fixture.manager.inTransaction(() -> {
            Connection first = fixture.jdbc.read(JdbcTransactionChecks::statementConnection);
            check(first == fixture.jdbc.write(JdbcTransactionChecks::statementConnection), "Write should join");
            check(first == fixture.jdbc.lockingRead(LockMode.SHARED, (statements, clause) -> {
                check(clause.equals("FOR SHARE"), "Expected shared row lock");
                return statementConnection(statements);
            }), "Locking read should join");
            check(first == fixture.jdbc.lockingRead(LockMode.EXCLUSIVE, (statements, clause) -> {
                check(clause.equals("FOR UPDATE"), "Expected exclusive row lock");
                return statementConnection(statements);
            }), "Exclusive read should join");
            check(fixture.events.equals(List.of("open", "read-committed", "auto-commit-off")),
                    "Setup should precede callback without release");
            return first;
        });
        fixture.verifyEvents("open", "read-committed", "auto-commit-off", "commit",
                "auto-commit-on", "restore-isolation", "close");

        check(used != fixture.jdbc.read(JdbcTransactionChecks::statementConnection),
                "Ordinary read should borrow a different connection after commit");
        check(fixture.events.subList(7, 9).equals(List.of("open", "close")), "Read connection should close");
        expect(IllegalStateException.class, () -> fixture.jdbc.write(JdbcTransactionChecks::statementConnection));
        for (LockMode mode : LockMode.values()) {
            expect(IllegalStateException.class, () -> fixture.jdbc.lockingRead(mode,
                    (statements, clause) -> { throw new AssertionError("Locking operation should not run"); }));
        }
        check(fixture.events.size() == 9, "Operations requiring a transaction should not acquire connections");
        fixture.verifyReusable();
    }

    private static void nestedTransactions() {
        Fixture fixture = new Fixture();
        fixture.manager.inTransaction(() -> {
            Connection outer = fixture.jdbc.read(JdbcTransactionChecks::statementConnection);
            fixture.manager.inTransaction(() -> {
                check(outer == fixture.jdbc.write(JdbcTransactionChecks::statementConnection),
                        "Nested write should join");
            });
            check(!fixture.events.contains("commit"), "Nested success should leave commit to the outer transaction");
        });
        fixture.verifyEvents("open", "read-committed", "auto-commit-off", "commit",
                "auto-commit-on", "restore-isolation", "close");

        ApplicationException business = new ApplicationException(ApplicationErrorCode.CONFLICT, "Conflict.");
        fixture.events.clear();
        ApplicationException failure = expect(ApplicationException.class, () -> fixture.manager.inTransaction(() -> {
            fixture.manager.inTransaction(() -> fixture.jdbc.write(JdbcTransactionChecks::statementConnection));
            throw business;
        }));
        check(failure == business && failure.code() == ApplicationErrorCode.CONFLICT, "Business failure changed");
        fixture.verifyRollback();

        fixture.events.clear();
        IllegalStateException nested = new IllegalStateException("Nested failure");
        check(expect(IllegalStateException.class, () -> fixture.manager.inTransaction(() ->
                fixture.manager.inTransaction(() -> { throw nested; }))) == nested, "Nested failure should propagate");
        fixture.verifyRollback();

        fixture.events.clear();
        ApplicationException rollbackOnly = expectPersistenceFailure(() -> fixture.manager.inTransaction(() -> {
            check(expect(IllegalStateException.class, () -> fixture.manager.inTransaction(() -> { throw nested; }))
                    == nested, "Nested failure should propagate to the outer operation");
            expect(IllegalStateException.class,
                    () -> fixture.manager.inTransaction(() -> { throw new IllegalStateException("Second failure"); }));
            fixture.jdbc.write(JdbcTransactionChecks::statementConnection);
        }));
        check(rollbackOnly.getCause() == nested, "Rollback-only failure should retain the first cause");
        fixture.verifyRollback();
        fixture.verifyReusable();
    }

    private static void operationFailures() {
        Fixture fixture = new Fixture();
        SQLException sql = new SQLException("private SQL details");
        ApplicationException rollbackOnly = expectPersistenceFailure(() -> fixture.manager.inTransaction(() -> {
            ApplicationException failure = expectPersistenceFailure(() -> fixture.jdbc.read(statements -> { throw sql; }));
            check(infrastructureCause(failure, InfrastructureErrorCode.PERSISTENCE_FAILURE).getCause() == sql,
                    "Original SQL exception should survive");
            check(!failure.toString().contains("private SQL details"), "User-facing message should omit SQL details");
        }));
        check(rollbackOnly.getCause() instanceof ApplicationException, "Caught SQL error should poison the transaction");
        fixture.verifyRollback();

        fixture.events.clear();
        DomainException domain = new DomainException(DomainErrorCode.INVALID_VALUE, "Invalid creation value.");
        ApplicationException abortedWrite = expectPersistenceFailure(() -> fixture.manager.inTransaction(() -> {
            check(expect(DomainException.class, () -> fixture.jdbc.write(statements -> { throw domain; })) == domain,
                    "Write callback should retain original Domain error");
        }));
        check(abortedWrite.getCause() == domain, "Caught write failure should poison the transaction");
        fixture.verifyRollback();

        fixture.events.clear();
        AssertionError lockFailure = new AssertionError("Failed to materialize the locked row");
        ApplicationException abortedLock = expectPersistenceFailure(() -> fixture.manager.inTransaction(() -> {
            check(expect(AssertionError.class, () -> fixture.jdbc.lockingRead(LockMode.SHARED,
                    (statements, clause) -> { throw lockFailure; })) == lockFailure,
                    "Locking read should preserve the callback error");
        }));
        check(abortedLock.getCause() == lockFailure, "Caught locking read failure should poison the transaction");
        fixture.verifyRollback();

        fixture.events.clear();
        ApplicationException invalidMode = expectPersistenceFailure(() -> fixture.manager.inTransaction(() ->
                expect(NullPointerException.class, () -> fixture.jdbc.lockingRead(null, (statements, clause) -> 1))));
        check(invalidMode.getCause() instanceof NullPointerException, "Lock setup should use the rollback boundary");
        fixture.verifyRollback();

        fixture.events.clear();
        InfrastructureException badData = new InfrastructureException(InfrastructureErrorCode.DATA_INTEGRITY_FAILURE,
                "Stored data is invalid.", domain);
        ApplicationException mapping = expectPersistenceFailure(() -> fixture.jdbc.read(statements -> { throw badData; }));
        check(infrastructureCause(mapping, InfrastructureErrorCode.DATA_INTEGRITY_FAILURE) == badData,
                "Invalid persisted data should retain its typed cause");
        fixture.verifyEvents("open", "close");

        fixture.events.clear();
        fixture.failures.put("close", sql);
        check(expect(DomainException.class, () -> fixture.jdbc.read(statements -> { throw domain; })) == domain,
                "Temporary read cleanup should preserve the callback failure");
        check(domain.getSuppressed().length == 1 && domain.getSuppressed()[0] == sql,
                "Temporary read close failure should be suppressed");
        ApplicationException readClose = expectPersistenceFailure(() -> fixture.jdbc.read(statements -> null));
        check(infrastructureCause(readClose, InfrastructureErrorCode.PERSISTENCE_FAILURE).getCause() == sql,
                "Temporary read close failure should be translated");
        fixture.verifyEvents("open", "close", "open", "close");
    }

    private static void failuresAfterRepositoryInsert() {
        Fixture fixture = new Fixture();
        JdbcMajorRepository majors = new JdbcMajorRepository(fixture.jdbc);
        SQLException lostKey = new SQLException("Generated key extraction failed.");
        fixture.failures.put("generated-keys", lostKey);
        ApplicationException afterKeyFailure = expectPersistenceFailure(() -> fixture.manager.inTransaction(() -> {
            ApplicationException failure = expectPersistenceFailure(() -> majors.insert("Mathematics"));
            check(infrastructureCause(failure, InfrastructureErrorCode.PERSISTENCE_FAILURE).getCause() == lostKey,
                    "Generated-key failure should retain its SQL cause");
        }));
        check(afterKeyFailure.getCause() instanceof ApplicationException, "Caught key failure should abort the write");
        fixture.verifyEvents("open", "read-committed", "auto-commit-off", "insert", "generated-keys",
                "rollback", "auto-commit-on", "restore-isolation", "close");

        fixture.failures.clear();
        fixture.events.clear();
        ApplicationException afterConstructionFailure = expectPersistenceFailure(() ->
                fixture.manager.inTransaction(() -> expect(DomainException.class, () -> majors.insert(" "))));
        check(afterConstructionFailure.getCause() instanceof DomainException,
                "A bad creation value discovered after insertion should remain a Domain error");
        fixture.verifyEvents("open", "read-committed", "auto-commit-off", "insert", "generated-keys", "close-keys",
                "rollback", "auto-commit-on", "restore-isolation", "close");
    }

    private static void acquisitionAndInitializationFailures() {
        Fixture fixture = new Fixture();
        SQLException offline = new SQLException("Database offline.");
        fixture.failures.put("open", offline);
        ApplicationException acquire = expectPersistenceFailure(() -> fixture.manager.inTransaction(unexpectedOperation()));
        check(infrastructureCause(acquire, InfrastructureErrorCode.DATABASE_UNAVAILABLE).getCause() == offline,
                "Transaction connection failure should retain cause");
        ApplicationException read = expectPersistenceFailure(() -> fixture.jdbc.read(statements -> {
            throw new AssertionError("Read callback should not run");
        }));
        check(infrastructureCause(read, InfrastructureErrorCode.DATABASE_UNAVAILABLE).getCause() == offline,
                "Temporary connection failure should retain cause");
        fixture.verifyEvents("open", "open");

        fixture.events.clear();
        fixture.failures.clear();
        SQLException init = new SQLException("Could not set auto-commit.");
        SQLException close = new SQLException("Could not close.");
        fixture.failures.put("auto-commit-off", init);
        fixture.failures.put("close", close);
        ApplicationException initialize = expectPersistenceFailure(() ->
                fixture.manager.inTransaction(unexpectedOperation()));
        check(infrastructureCause(initialize, InfrastructureErrorCode.PERSISTENCE_FAILURE).getCause() == init,
                "Initialization failure should retain cause");
        checkSuppressed(initialize, close);
        fixture.verifyRollback();
        fixture.verifyReusable();
    }

    private static void completionFailures() {
        Fixture fixture = new Fixture();
        SQLException commit = new SQLException("Commit failed.");
        SQLException rollback = new SQLException("Rollback failed.");
        SQLException close = new SQLException("Close failed.");
        fixture.failures.put("commit", commit);
        fixture.failures.put("rollback", rollback);
        fixture.failures.put("close", close);
        ApplicationException failedCommit = expectPersistenceFailure(() -> fixture.manager.inTransaction(() -> 1));
        check(failedCommit.getMessage().contains("outcome is uncertain"), "Commit failure should report uncertainty");
        check(infrastructureCause(failedCommit, InfrastructureErrorCode.PERSISTENCE_FAILURE).getCause() == commit,
                "Commit failure should remain primary");
        checkSuppressed(failedCommit, rollback, close);
        fixture.verifyEvents("open", "read-committed", "auto-commit-off", "commit", "rollback", "close");
        fixture.verifyReusable();

        fixture.events.clear();
        SQLException restore = new SQLException("Restore failed.");
        fixture.failures.put("auto-commit-on", restore);
        fixture.failures.put("close", close);
        ApplicationException cleanup = expectPersistenceFailure(() -> fixture.manager.inTransaction(() -> 1));
        check(cleanup.getMessage().contains("committed"), "Post-commit failure should report the successful commit");
        check(infrastructureCause(cleanup, InfrastructureErrorCode.PERSISTENCE_FAILURE).getCause() == restore,
                "Restoration failure should remain primary");
        checkSuppressed(cleanup, close);
        fixture.verifyEvents("open", "read-committed", "auto-commit-off", "commit",
                "auto-commit-on", "restore-isolation", "close");
        fixture.verifyReusable();

        fixture.events.clear();
        fixture.failures.put("rollback", rollback);
        AssertionError callback = new AssertionError("Callback failed.");
        check(expect(AssertionError.class, () -> fixture.manager.inTransaction(() -> { throw callback; })) == callback,
                "Callback error should remain primary when rollback fails");
        checkSuppressed(callback, rollback);
        fixture.verifyEvents("open", "read-committed", "auto-commit-off", "rollback", "close");
        fixture.verifyReusable();
    }

    private static void checkSuppressed(Throwable primary, Throwable... causes) {
        Throwable[] suppressed = primary.getSuppressed();
        check(suppressed.length == causes.length, "Unexpected number of cleanup failures");
        for (int index = 0; index < causes.length; index++) {
            check(suppressed[index].getCause() == causes[index], "Cleanup failure should retain its cause");
        }
    }

    private static InfrastructureException infrastructureCause(ApplicationException failure, InfrastructureErrorCode code) {
        check(failure.getCause() instanceof InfrastructureException, "Infrastructure cause expected");
        InfrastructureException cause = (InfrastructureException) failure.getCause();
        check(cause.code() == code, "Unexpected infrastructure error code");
        return cause;
    }

    private static ApplicationException expectPersistenceFailure(Runnable operation) {
        ApplicationException failure = expect(ApplicationException.class, operation);
        check(failure.code() == ApplicationErrorCode.PERSISTENCE_FAILURE, "Expected application persistence failure");
        return failure;
    }

    private static Runnable unexpectedOperation() {
        return () -> { throw new AssertionError("Callback should not run"); };
    }

    private static Connection statementConnection(JdbcConnectionProvider.Statements statements) throws SQLException {
        try (PreparedStatement statement = statements.prepareStatement("SELECT 1")) {
            return statement.getConnection();
        }
    }

    static <T extends Throwable> T expect(Class<T> type, Runnable operation) {
        try {
            operation.run();
        } catch (Throwable failure) {
            if (type.isInstance(failure)) {
                return type.cast(failure);
            }
            throw new AssertionError("Unexpected failure type", failure);
        }
        throw new AssertionError("Expected " + type.getSimpleName());
    }

    static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static <T> T stub(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static final class Fixture {
        private final List<String> events = new ArrayList<>();
        private final Map<String, SQLException> failures = new HashMap<>();
        private final JdbcTransactionManager manager = new JdbcTransactionManager(stub(DataSource.class,
                (proxy, method, args) -> {
                    if (!method.getName().equals("getConnection")) {
                        throw new AssertionError(method.getName());
                    }
                    event("open");
                    return newConnection();
                }));
        private final JdbcConnectionProvider jdbc = manager.connectionProvider();

        private Connection newConnection() {
            return stub(Connection.class, (proxy, method, args) -> switch (method.getName()) {
                case "getTransactionIsolation" -> Connection.TRANSACTION_REPEATABLE_READ;
                case "getAutoCommit" -> true;
                case "prepareStatement" -> stub(PreparedStatement.class, (statement, call, arguments) ->
                        switch (call.getName()) {
                            case "getConnection" -> proxy;
                            case "setString" -> null;
                            case "executeUpdate" -> {
                                event("insert");
                                yield 1;
                            }
                            case "getGeneratedKeys" -> generatedKeys();
                            case "close" -> null;
                            default -> throw new AssertionError(call.getName());
                        });
                case "setTransactionIsolation" -> event((int) args[0] == Connection.TRANSACTION_READ_COMMITTED
                        ? "read-committed" : "restore-isolation");
                case "setAutoCommit" -> event((boolean) args[0] ? "auto-commit-on" : "auto-commit-off");
                case "commit", "rollback", "close" -> event(method.getName());
                default -> throw new AssertionError(method.getName());
            });
        }

        private ResultSet generatedKeys() throws SQLException {
            event("generated-keys");
            int[] position = {0};
            return stub(ResultSet.class, (proxy, method, args) -> switch (method.getName()) {
                case "next" -> position[0]++ == 0;
                case "getLong" -> 42L;
                case "close" -> event("close-keys");
                default -> throw new AssertionError(method.getName());
            });
        }

        private Object event(String action) throws SQLException {
            events.add(action);
            SQLException failure = failures.get(action);
            if (failure != null) {
                throw failure;
            }
            return null;
        }

        private void verifyEvents(String... expected) {
            check(events.equals(List.of(expected)), "Unexpected connection lifecycle " + events);
        }

        private void verifyRollback() {
            verifyEvents("open", "read-committed", "auto-commit-off", "rollback",
                    "auto-commit-on", "restore-isolation", "close");
        }

        private void verifyReusable() {
            failures.clear();
            events.clear();
            expect(IllegalStateException.class, () -> jdbc.write(JdbcTransactionChecks::statementConnection));
            manager.inTransaction(() -> 1);
            verifyEvents("open", "read-committed", "auto-commit-off", "commit",
                    "auto-commit-on", "restore-isolation", "close");
        }
    }
}

package com.studypal;

import com.studypal.application.access.Actor;
import com.studypal.application.account.AccountService;
import com.studypal.application.account.AuthenticationService;
import com.studypal.application.account.port.PasswordHasher;
import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.PasswordHash;
import com.studypal.domain.model.user.account.UserAccount;
import com.studypal.domain.model.user.account.Username;
import com.studypal.infrastructure.config.DatabaseConfig;

import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.studypal.ApplicationMySqlFixture.*;
import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.application.error.ApplicationErrorCode.*;

public final class LoginIdentifierMySqlChecks {
    private final ApplicationMySqlFixture f = new ApplicationMySqlFixture();

    public static void main(String[] args) throws SQLException {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use a disposable schema with demo fixtures");
        var suite = new LoginIdentifierMySqlChecks();
        suite.comparisonAndUniqueness();
        suite.emailChangesAndRollback();
        suite.concurrentReservations();
        System.out.println("Passed P03 identifier checks and six ordered MySQL races.");
    }

    private void comparisonAndUniqueness() throws SQLException {
        check(count("SELECT COUNT(*) FROM LOGIN_IDENTIFIER WHERE user_id BETWEEN 1 AND 9") == 18,
                "All demo accounts, including the disabled student, need both reservations");
        check(owner("demo.disabled") == 9 && owner("blair@studypal.test") == 9,
                "Disabled demo account must own both keys");
        var same = create("Sáme@id.test", "Sáme@id.test", 940001).identity();
        long id = same.userId().value();
        check(reservations(id) == 1 && f.auth.authenticate("same@id.test  ", PASSWORD).equals(same),
                "Case, precomposed accents and trailing spaces must follow the collation");
        var decomposed = create("Sa\u0301me@id.test", "distinct@id.test", 940002).identity();
        check(f.auth.authenticate("Sa\u0301me@id.test", PASSWORD).equals(decomposed),
                "The database comparison must preserve the distinction for this combining sequence");
        fails(INVALID_CREDENTIALS, () -> f.auth.authenticate("\uD800", PASSWORD));

        create("z-reserved-username@id.test", "z-reserved-email@id.test", 940003);
        fails(DUPLICATE_RESOURCE, () -> create("Z-RESERVED-USERNAME@id.test ", "a-free@id.test", 940004));
        fails(DUPLICATE_RESOURCE, () -> create("a-free@id.test", "Z-RESERVED-EMAIL@id.test", 940005));
        fails(DUPLICATE_RESOURCE, () -> create("Z-RESERVED-EMAIL@id.test", "a-free@id.test", 940006));
        fails(DUPLICATE_RESOURCE, () -> create("a-free@id.test", "Z-RESERVED-USERNAME@id.test", 940007));
        fails(DUPLICATE_RESOURCE, () -> create("blair@studypal.test", "a-free@id.test", 940008));
        fails(DUPLICATE_RESOURCE, () -> create("a-free@id.test", "profile-failure@id.test", 940001));
        check(count("SELECT COUNT(*) FROM USER_ACCOUNT WHERE username = ? OR email = ?",
                        "a-free@id.test", "a-free@id.test") == 0 && owner("a-free@id.test") == 0
                        && owner("profile-failure@id.test") == 0,
                "Conflicts on the second reservation or on the role profile must roll back all writes");
    }

    private void emailChangesAndRollback() throws SQLException {
        var original = f.users.findByLoginIdentifier("same@id.test").orElseThrow();
        var student = new Actor(original.getId());
        long id = original.getId().value();
        f.accounts.updateProfile(student, detailsFor("updated@id.test"));
        check(owner("same@id.test") == id && owner("updated@id.test") == id && reservations(id) == 2,
                "Changing an email equal to the username must preserve the username reservation");
        f.accounts.updateAccountDetails(ADMIN, student.userId(), detailsFor("UPDATED@id.test"));
        check(reservations(id) == 2 && owner("updated@id.test") == id,
                "Changing only the email spelling must reuse its key");
        fails(DUPLICATE_RESOURCE, () -> f.accounts.updateAccountDetails(ADMIN, student.userId(),
                detailsFor("blair@studypal.test")));
        fails(DUPLICATE_RESOURCE, () -> f.accounts.updateProfile(student, detailsFor("z-reserved-username@id.test")));
        check(f.accounts.profile(student).email().value().equals("UPDATED@id.test") && reservations(id) == 2,
                "A failed update must preserve the account and its reservations");

        // Catch the repository failure inside the transaction to exercise rollback-only behavior.
        fails(PERSISTENCE_FAILURE, () -> f.transactions.inTransaction(() -> {
            var current = f.users.findById(student.userId()).orElseThrow();
            current.changeEmail(new EmailAddress("rolled-back@id.test"));
            f.users.update(current);
            current.changeEmail(new EmailAddress("z-reserved-email@id.test"));
            try {
                f.users.update(current);
            } catch (ApplicationException failure) {
                check(failure.code() == DUPLICATE_RESOURCE, "Reservation must return a typed duplicate error");
            }
        }));
        check(owner("rolled-back@id.test") == 0 && owner("updated@id.test") == id,
                "A caught duplicate must roll back previous writes in the same transaction");

        var gate = new Gate();
        var gatedAuth = new AuthenticationService(f.transactions, f.users, new PasswordHasher() {
            @Override public PasswordHash hash(String password) { return f.passwords.hash(password); }

            @Override public boolean verify(String password, PasswordHash hash) {
                f.transactions.requireNoTransaction();
                gate.pauseOnce();
                return f.passwords.verify(password, hash);
            }

            @Override public void verifyDummy(String password) { f.passwords.verifyDummy(password); }

            @Override public String credentialVersion(PasswordHash hash) {
                return f.passwords.credentialVersion(hash);
            }
        }, f.policy);
        race(gate, () -> fails(INVALID_CREDENTIALS, () -> gatedAuth.authenticate("updated@id.test", PASSWORD)),
                null, () -> f.accounts.updateAccountDetails(ADMIN, student.userId(), detailsFor("same@id.test")));
        check(owner("updated@id.test") == 0 && reservations(id) == 1,
                "Changing back to the username must release only the old email key");
        check(create("reclaimed", "updated@id.test", 940009).identity().userId().value() == owner("updated@id.test"),
                "An unused previous email must be available to another account");
    }

    private void concurrentReservations() throws SQLException {
        var gate = new Gate();
        var creator = pausedWriter("insert", gate);
        raceOnSqlLock(gate, "LOGIN_IDENTIFIER",
                () -> create(creator, "cross-winner", "cross@id.test", 940010),
                () -> fails(DUPLICATE_RESOURCE, () -> create("cross@id.test", "a-cross-loser@id.test", 940011)));
        check(owner("cross@id.test") == owner("cross-winner") && owner("a-cross-loser@id.test") == 0
                        && count("SELECT COUNT(*) FROM USER_ACCOUNT WHERE username = ?", "cross@id.test") == 0,
                "The losing cross-field creation must roll back its account and any earlier reservation");

        var first = create("first-writer", "first-old@id.test", 940012).identity().actor();
        var second = create("second-writer", "second-old@id.test", 940013).identity().actor();
        long firstId = first.userId().value();
        long secondId = second.userId().value();
        var claim = new Gate();
        var updating = pausedWriter("update", claim);
        raceOnSqlLock(claim, "LOGIN_IDENTIFIER",
                () -> updating.updateProfile(first, detailsFor("create-versus-update@id.test")),
                () -> fails(DUPLICATE_RESOURCE, () -> create("create-versus-update@id.test", "a-unused@id.test", 940014)));
        check(owner("create-versus-update@id.test") == firstId && owner("a-unused@id.test") == 0,
                "An edit must win the namespace claim before a conflicting creation can commit");

        var rollback = new Gate();
        var losingCreator = pausedWriter("insert", rollback);
        raceOnSqlLock(rollback, "LOGIN_IDENTIFIER", () -> fails(DUPLICATE_RESOURCE,
                        () -> create(losingCreator, "rollback-claimant", "rollback-claim@id.test", 940012)),
                () -> f.accounts.updateProfile(first, detailsFor("rollback-claim@id.test")));
        check(owner("rollback-claim@id.test") == firstId && owner("rollback-claimant") == 0
                        && count("SELECT COUNT(*) FROM USER_ACCOUNT WHERE username = ?", "rollback-claimant") == 0,
                "A waiting edit may claim the key when a conflicting creation rolls back");

        var shared = new Gate();
        var claimant = pausedWriter("update", shared);
        raceOnSqlLock(shared, "LOGIN_IDENTIFIER", () -> claimant.updateProfile(first, detailsFor("shared@id.test")),
                () -> fails(DUPLICATE_RESOURCE, () -> f.accounts.updateProfile(second, detailsFor("shared@id.test"))));
        check(owner("shared@id.test") == firstId && owner("second-old@id.test") == secondId,
                "The losing edit must keep its previous reservation");

        var release = new Gate();
        var releasing = pausedWriter("update", release);
        raceOnSqlLock(release, "LOGIN_IDENTIFIER", () -> releasing.updateProfile(first, detailsFor("moved@id.test")),
                () -> f.accounts.updateProfile(second, detailsFor("shared@id.test")));
        check(owner("moved@id.test") == firstId && owner("shared@id.test") == secondId
                        && owner("second-old@id.test") == 0,
                "A contender may claim an old key once the transaction releasing it commits");

        var sameAccount = new Gate();
        var firstEdit = pausedWriter("update", sameAccount);
        raceOnSqlLock(sameAccount, "USER_ACCOUNT", () -> firstEdit.updateProfile(first, detailsFor("middle@id.test")),
                () -> f.accounts.updateProfile(first, detailsFor("final@id.test")));
        check(owner("final@id.test") == firstId && owner("middle@id.test") == 0 && owner("moved@id.test") == 0
                        && reservations(firstId) == 2,
                "The second writer must compare and release the current account's email reservation");
    }

    private static void raceOnSqlLock(Gate gate, String table, Runnable first, Runnable second) {
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var firstResult = workers.submit(first);
            try {
                await(gate.reached);
                var secondResult = workers.submit(second);
                try {
                    awaitMySqlWait(table);
                } finally {
                    gate.release.countDown();
                }
                completed(firstResult);
                completed(secondResult);
            } finally {
                gate.release.countDown();
            }
        }
    }

    private static void awaitMySqlWait(String table) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        try (var connection = DatabaseConfig.dataSource().getConnection();
             var statement = connection.prepareStatement("""
                     SELECT 1 FROM performance_schema.data_lock_waits w
                     JOIN performance_schema.data_locks l ON l.ENGINE = w.ENGINE
                         AND l.ENGINE_LOCK_ID = w.REQUESTING_ENGINE_LOCK_ID
                     WHERE l.OBJECT_SCHEMA = DATABASE() AND UPPER(l.OBJECT_NAME) = ? LIMIT 1
                     """)) {
            statement.setString(1, table);
            statement.setQueryTimeout(5);
            while (System.nanoTime() < deadline) {
                try (var rows = statement.executeQuery()) {
                    if (rows.next()) {
                        return;
                    }
                }
                Thread.sleep(20);
            }
            throw new AssertionError("Contender did not wait for a MySQL lock on " + table);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while observing a MySQL lock", failure);
        } catch (SQLException failure) {
            throw new AssertionError("Could not observe a MySQL lock", failure);
        }
    }

    private AccountService pausedWriter(String method, Gate gate) {
        var port = after(UserAccountRepository.class, f.users, method, args -> true, gate::pauseOnce);
        return f.accounts(port, f.students, f.courses, f.passwords);
    }

    private AccountService.Profile create(String user, String email, long number) {
        return create(f.accounts, user, email, number);
    }

    private static AccountService.Profile create(AccountService service, String user, String email, long number) {
        return service.createStudent(ADMIN, new Username(user), detailsFor(email), PASSWORD, student(number, MAJOR));
    }

    private static AccountService.Details detailsFor(String email) {
        return new AccountService.Details(new EmailAddress(email), "Identifier check", null);
    }

    private long owner(String key) {
        return f.users.findByLoginIdentifier(key).map(UserAccount::getId).map(UserId::value).orElse(0L);
    }

    private static long reservations(long id) throws SQLException {
        return count("SELECT COUNT(*) FROM LOGIN_IDENTIFIER WHERE user_id = ?", id);
    }

    private static long count(String query, Object... parameters) throws SQLException {
        try (var connection = DatabaseConfig.dataSource().getConnection();
             var statement = connection.prepareStatement(query)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            try (var rows = statement.executeQuery()) {
                check(rows.next(), "Missing count result");
                return rows.getLong(1);
            }
        }
    }
}

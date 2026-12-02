package com.studypal.infrastructure.bootstrap;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.account.AuthenticationService;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.model.user.Department;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.Username;
import com.studypal.domain.model.user.admin.AdminNumber;
import com.studypal.infrastructure.config.DatabaseConfig;
import com.studypal.infrastructure.persistence.jdbc.account.JdbcAdminRepository;
import com.studypal.infrastructure.persistence.jdbc.account.JdbcUserAccountRepository;
import com.studypal.infrastructure.persistence.jdbc.transaction.JdbcTransactionManager;
import com.studypal.infrastructure.security.Argon2PasswordHasher;

import javax.sql.DataSource;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.studypal.application.error.ApplicationErrorCode.CONFLICT;

public final class InitialAdministratorMySqlChecks {
    private static final String TEST_PASSWORD = "Disposable bootstrap test password";
    private static final Department DEPARTMENT = new Department("Test Operations");

    public static void main(String[] args) throws Exception {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use a new disposable schema without fixtures");
        var source = DatabaseConfig.dataSource();
        var transactions = new JdbcTransactionManager(source);
        var accounts = new JdbcUserAccountRepository(transactions.connectionProvider());
        var admins = new JdbcAdminRepository(transactions.connectionProvider());
        var rolledBack = new Username("bootstrap.rollback");
        try {
            InitialAdministrator.provision(source, rolledBack, new EmailAddress("rollback@bootstrap.test"),
                    "Rolled Back", null, DEPARTMENT, TEST_PASSWORD.toCharArray());
            throw new AssertionError("Invalid role profile was allowed");
        } catch (DomainException expected) {
            check(accounts.findByLoginIdentifier(rolledBack.value()).isEmpty()
                            && accounts.findByLoginIdentifier("rollback@bootstrap.test").isEmpty(),
                    "Failed role creation must roll back the account and both reservations");
        }
        var start = new CountDownLatch(1);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = workers.submit(() -> tryBootstrap(source, start, 30_001));
            var second = workers.submit(() -> tryBootstrap(source, start, 30_002));
            start.countDown();
            var a = first.get(12, TimeUnit.SECONDS);
            var b = second.get(12, TimeUnit.SECONDS);
            check(a.isPresent() != b.isPresent(), "Exactly one concurrent bootstrap may create an administrator");
            var winner = a.or(() -> b).orElseThrow();
            var auth = new AuthenticationService(transactions, accounts, new Argon2PasswordHasher(), new AccessPolicy());
            var identity = auth.authenticate(winner.value(), TEST_PASSWORD);
            var roleProfile = admins.findById(identity.userId()).orElseThrow();
            check(auth.authenticate(roleProfile.adminNo().value() + "@bootstrap.test", TEST_PASSWORD).equals(identity),
                    "Bootstrap must also reserve the email for the new administrator");
            check(identity.role() == Role.ADMIN && roleProfile.department().equals(DEPARTMENT)
                            && winner.value().endsWith(Long.toString(roleProfile.adminNo().value()))
                            && accounts.findActiveAdministratorIds().equals(List.of(identity.userId())),
                    "Bootstrap must create one authenticating administrator with the supplied business number");
        }
        check(tryBootstrap(source, start, 30_003).isEmpty(), "Bootstrap must reject repeat provisioning");
        System.out.println("Passed first-administrator bootstrap, transaction rollback, and concurrent first-run checks.");
    }

    private static Optional<Username> tryBootstrap(DataSource source, CountDownLatch start, long number)
            throws InterruptedException {
        check(start.await(5, TimeUnit.SECONDS), "Bootstrap start timed out");
        var username = new Username("bootstrap." + number);
        try {
            InitialAdministrator.provision(source, username, new EmailAddress(number + "@bootstrap.test"),
                    "First Administrator", new AdminNumber(number), DEPARTMENT, TEST_PASSWORD.toCharArray());
            return Optional.of(username);
        } catch (ApplicationException failure) {
            check(failure.code() == CONFLICT, "Unexpected bootstrap failure: " + failure.code());
            return Optional.empty();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

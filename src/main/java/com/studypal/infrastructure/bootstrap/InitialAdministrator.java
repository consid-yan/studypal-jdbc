package com.studypal.infrastructure.bootstrap;

import com.studypal.application.error.ApplicationException;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.Department;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.Username;
import com.studypal.domain.model.user.admin.Admin;
import com.studypal.domain.model.user.admin.AdminNumber;
import com.studypal.infrastructure.config.DatabaseConfig;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.account.JdbcAdminRepository;
import com.studypal.infrastructure.persistence.jdbc.account.JdbcUserAccountRepository;
import com.studypal.infrastructure.persistence.jdbc.transaction.JdbcTransactionManager;
import com.studypal.infrastructure.security.Argon2PasswordHasher;

import javax.sql.DataSource;
import java.time.Instant;
import java.util.Arrays;

import static com.studypal.application.error.ApplicationErrorCode.CONFLICT;
import static com.studypal.application.validation.StorageLimits.*;

/** Operator entry point for a new installation with no accounts. */
public final class InitialAdministrator {
    private InitialAdministrator() { }

    public static void main(String[] args) {
        var console = System.console();
        if (console == null || args.length != 0) {
            throw new IllegalArgumentException("Run first-administrator setup in a terminal without arguments.");
        }
        var username = new Username(console.readLine("Username: "));
        var email = new EmailAddress(console.readLine("Email: "));
        var fullName = console.readLine("Full name: ");
        var number = new AdminNumber(Long.parseLong(console.readLine("Administrator number: ")));
        var department = new Department(console.readLine("Department: "));
        char[] password = console.readPassword("Password: ");
        if (password == null) {
            throw new IllegalArgumentException("A password is required.");
        }
        try {
            UserId id = provision(DatabaseConfig.dataSource(), username, email, fullName, number, department, password);
            console.printf("Initial administrator created with account ID %d.%n", id.value());
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    // The configured data source opens a physical session per transaction. Closing it releases the bootstrap lock.
    static UserId provision(DataSource directSource, Username username, EmailAddress email, String fullName,
                            AdminNumber number, Department department, char[] password) {
        varchar(username.value(), 50, "Username");
        varchar(email.value(), 254, "Email");
        varchar(nonblank(fullName, "Full name"), 100, "Full name");
        varchar(department.name(), 100, "Department");
        var hash = new Argon2PasswordHasher().hash(new String(password));
        var transactions = new JdbcTransactionManager(directSource);
        var jdbc = transactions.connectionProvider();
        var accounts = new JdbcUserAccountRepository(jdbc);
        var admins = new JdbcAdminRepository(jdbc);
        return transactions.inTransaction(() -> {
            claimEmptyInstallation(jdbc);
            UserId id = accounts.insert(username, email, hash, fullName, Role.ADMIN,
                    micros(Instant.now()), null, AccountStatus.ACTIVE).getId();
            admins.insert(new Admin(id, number, department, null));
            return id;
        });
    }

    private static void claimEmptyInstallation(JdbcConnectionProvider jdbc) {
        jdbc.write(statements -> {
            try (var acquire = statements.prepareStatement(
                    "SELECT GET_LOCK(SHA2(CONCAT('studypal:bootstrap:', LOWER(DATABASE())), 256), 5)");
                 var result = acquire.executeQuery()) {
                if (!result.next() || result.getInt(1) != 1) {
                    throw new ApplicationException(CONFLICT, "Could not acquire the installation bootstrap lock.");
                }
            }
            try (var find = statements.prepareStatement("SELECT 1 FROM USER_ACCOUNT LIMIT 1");
                 var accounts = find.executeQuery()) {
                if (accounts.next()) {
                    throw new ApplicationException(CONFLICT, "Bootstrap requires a database with no accounts.");
                }
            }
            return null;
        });
    }
}

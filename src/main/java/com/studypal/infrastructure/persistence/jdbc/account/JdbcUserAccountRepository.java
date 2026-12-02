package com.studypal.infrastructure.persistence.jdbc.account;

import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.PasswordHash;
import com.studypal.domain.model.user.account.PhoneNumber;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.UserAccount;
import com.studypal.domain.model.user.account.Username;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider.Statements;
import com.studypal.infrastructure.persistence.jdbc.JdbcResults;
import com.studypal.infrastructure.persistence.jdbc.JdbcWrites;
import com.studypal.infrastructure.error.InfrastructureErrorCode;
import com.studypal.infrastructure.error.InfrastructureException;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static com.studypal.application.error.ApplicationErrorCode.RESOURCE_NOT_FOUND;
import static com.studypal.infrastructure.persistence.jdbc.JdbcTimes.getInstant;
import static com.studypal.infrastructure.persistence.jdbc.JdbcTimes.setInstant;
import static com.studypal.infrastructure.persistence.jdbc.JdbcTimes.toMicros;

public final class JdbcUserAccountRepository implements UserAccountRepository {
    private static final String SELECT = """
            SELECT ua.user_id, ua.username, ua.email, ua.password_hash, ua.full_name,
                   ua.role, ua.status, ua.phone, ua.created_at
            FROM USER_ACCOUNT ua
            """;
    private static final String BY_ID = SELECT + "WHERE ua.user_id = ?";
    private static final String LOGIN_KEY = """
            JOIN LOGIN_IDENTIFIER li ON li.user_id = ua.user_id
            WHERE li.identifier = ?
            """;
    private final JdbcConnectionProvider jdbc;

    public JdbcUserAccountRepository(JdbcConnectionProvider jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public UserAccount insert(Username username, EmailAddress email, PasswordHash passwordHash,
                              String fullName, Role role, Instant createdAt, PhoneNumber phone, AccountStatus status) {
        return jdbc.write(statements -> {
            Instant storedCreatedAt = toMicros(Objects.requireNonNull(createdAt, "createdAt"));
            UserId id;
            try (PreparedStatement statement = statements.prepareInsert("""
                    INSERT INTO USER_ACCOUNT (username, email, password_hash, full_name, role, status, phone, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """)) {
                statement.setString(1, username.value());
                statement.setString(2, email.value());
                statement.setString(3, passwordHash.value());
                statement.setString(4, fullName);
                statement.setString(5, role.name());
                statement.setString(6, status.name());
                statement.setString(7, phoneValue(phone));
                setInstant(statement, 8, storedCreatedAt);
                id = new UserId(JdbcWrites.insertAndGetId(statement));
            }
            for (String identifier : identifiersInKeyOrder(statements, id)) {
                reserve(statements, id, identifier);
            }
            return new UserAccount(id, username, email, passwordHash, fullName, role, storedCreatedAt, phone, status);
        });
    }

    private static List<String> identifiersInKeyOrder(Statements statements, UserId id) throws SQLException {
        try (PreparedStatement statement = statements.prepareStatement("""
                SELECT username AS identifier FROM USER_ACCOUNT WHERE user_id = ?
                UNION ALL
                SELECT email FROM USER_ACCOUNT WHERE user_id = ? AND email <> username
                ORDER BY identifier
                """)) {
            statement.setLong(1, id.value());
            statement.setLong(2, id.value());
            return JdbcResults.list(statement, row -> row.getString("identifier"));
        }
    }

    private static void reserve(Statements statements, UserId id, String identifier) throws SQLException {
        try (PreparedStatement statement = statements.prepareStatement("""
                INSERT INTO LOGIN_IDENTIFIER (identifier, user_id) VALUES (?, ?)
                """)) {
            statement.setString(1, identifier);
            statement.setLong(2, id.value());
            JdbcWrites.insert(statement);
        }
    }

    @Override
    public Optional<UserAccount> findById(UserId id) {
        return jdbc.read(statements -> findById(statements, BY_ID, id));
    }

    @Override
    public Optional<UserAccount> lockById(UserId id, LockMode mode) {
        return jdbc.lockingRead(mode, (statements, clause) -> findById(statements, BY_ID + " " + clause, id));
    }

    @Override
    public Optional<UserAccount> findByLoginIdentifier(String identifier) {
        return findByLogin(SELECT + LOGIN_KEY, identifier);
    }

    @Override
    public Optional<UserAccount> findByUsername(Username username) {
        return findByLogin(SELECT + LOGIN_KEY + "AND li.identifier = ua.username", username.value());
    }

    @Override
    public Optional<UserAccount> findByEmail(EmailAddress email) {
        return findByLogin(SELECT + LOGIN_KEY + "AND li.identifier = ua.email", email.value());
    }

    @Override
    public boolean existsByUsername(Username username) {
        return existsByLogin("SELECT 1 FROM USER_ACCOUNT ua " + LOGIN_KEY + "AND li.identifier = ua.username",
                username.value());
    }

    @Override
    public boolean existsByEmail(EmailAddress email) {
        return existsByLogin("SELECT 1 FROM USER_ACCOUNT ua " + LOGIN_KEY + "AND li.identifier = ua.email",
                email.value());
    }

    @Override
    public List<UserId> findActiveAdministratorIds() {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement("""
                    SELECT ua.user_id FROM USER_ACCOUNT ua
                    WHERE ua.role = 'ADMIN' AND ua.status = 'ACTIVE'
                    ORDER BY ua.user_id
                    """)) {
                return JdbcResults.list(statement, row -> new UserId(row.getLong("user_id")));
            }
        });
    }

    @Override
    public void update(UserAccount account) {
        jdbc.write(statements -> {
            UserId id = account.getId();
            String email = account.getEmail().value();
            EmailChange change = lockAndCompareEmail(statements, id, email);
            if (change.keyChanged() && !change.newEmailIsUsername()) {
                reserve(statements, id, email);
            }
            try (PreparedStatement statement = statements.prepareStatement("""
                    UPDATE USER_ACCOUNT SET email = ?, password_hash = ?, full_name = ?, phone = ?, status = ?
                    WHERE user_id = ?
                    """)) {
                statement.setString(1, email);
                statement.setString(2, account.getPasswordHash().value());
                statement.setString(3, account.getFullName());
                statement.setString(4, phoneValue(account.getPhone().orElse(null)));
                statement.setString(5, account.getStatus().name());
                statement.setLong(6, id.value());
                JdbcWrites.update(statement, statements, "SELECT 1 FROM USER_ACCOUNT WHERE user_id = ? FOR UPDATE",
                        id.value());
            }
            if (change.keyChanged() && !change.previousEmailIsUsername()) {
                release(statements, id, change.previousEmail());
            }
            return null;
        });
    }

    private static EmailChange lockAndCompareEmail(Statements statements, UserId id, String email) throws SQLException {
        try (PreparedStatement statement = statements.prepareStatement("""
                SELECT email, email <> ? AS key_changed, username = ? AS new_is_username,
                       username = email AS previous_is_username
                FROM USER_ACCOUNT WHERE user_id = ? FOR UPDATE
                """)) {
            statement.setString(1, email);
            statement.setString(2, email);
            statement.setLong(3, id.value());
            return JdbcResults.one(statement, row -> new EmailChange(row.getString("email"),
                            row.getBoolean("key_changed"), row.getBoolean("new_is_username"),
                            row.getBoolean("previous_is_username")))
                    .orElseThrow(() -> new ApplicationException(RESOURCE_NOT_FOUND, "The account does not exist."));
        }
    }

    private static void release(Statements statements, UserId id, String identifier) throws SQLException {
        try (PreparedStatement statement = statements.prepareStatement("""
                DELETE FROM LOGIN_IDENTIFIER WHERE identifier = ? AND user_id = ?
                """)) {
            statement.setString(1, identifier);
            statement.setLong(2, id.value());
            if (statement.executeUpdate() != 1) {
                throw new InfrastructureException(InfrastructureErrorCode.PERSISTENCE_FAILURE,
                        "The account's previous email reservation was missing.");
            }
        }
    }

    private record EmailChange(String previousEmail, boolean keyChanged, boolean newEmailIsUsername,
                               boolean previousEmailIsUsername) { }

    private static Optional<UserAccount> findById(Statements statements, String sql, UserId id)
            throws SQLException {
        try (PreparedStatement statement = statements.prepareStatement(sql)) {
            statement.setLong(1, id.value());
            return JdbcResults.one(statement, JdbcUserAccountRepository::map);
        }
    }

    private Optional<UserAccount> findByLogin(String sql, String login) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(sql)) {
                statement.setString(1, login);
                return JdbcResults.one(statement, JdbcUserAccountRepository::map);
            }
        });
    }

    private boolean existsByLogin(String sql, String login) {
        return jdbc.read(statements -> {
            try (PreparedStatement statement = statements.prepareStatement(sql)) {
                statement.setString(1, login);
                return JdbcResults.exists(statement);
            }
        });
    }

    private static String phoneValue(PhoneNumber phone) {
        return phone == null ? null : phone.value();
    }

    private static UserAccount map(ResultSet row) throws SQLException {
        String phone = row.getString("phone");
        return new UserAccount(new UserId(row.getLong("user_id")), new Username(row.getString("username")),
                new EmailAddress(row.getString("email")), new PasswordHash(row.getString("password_hash")),
                row.getString("full_name"), Role.valueOf(row.getString("role")), getInstant(row, "created_at"),
                phone == null ? null : new PhoneNumber(phone), AccountStatus.valueOf(row.getString("status")));
    }
}

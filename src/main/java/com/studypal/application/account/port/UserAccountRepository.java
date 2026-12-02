package com.studypal.application.account.port;

import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.PasswordHash;
import com.studypal.domain.model.user.account.PhoneNumber;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.UserAccount;
import com.studypal.domain.model.user.account.Username;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Account persistence for authentication and administration. */
public interface UserAccountRepository {
    /** Inserts an account and reserves its distinct login identifiers in the current transaction. */
    UserAccount insert(Username username, EmailAddress email, PasswordHash passwordHash,
                       String fullName, Role role, Instant createdAt, PhoneNumber phone, AccountStatus status);

    Optional<UserAccount> findById(UserId id);

    /** Resolves a username or email using the database's shared login identifier comparison. */
    Optional<UserAccount> findByLoginIdentifier(String identifier);

    /** Looks up the username property using the shared login identifier comparison. */
    Optional<UserAccount> findByUsername(Username username);

    /** Looks up the email property using the shared login identifier comparison. */
    Optional<UserAccount> findByEmail(EmailAddress email);

    boolean existsByUsername(Username username);

    boolean existsByEmail(EmailAddress email);

    /** Returns the currently active administrator IDs for discovery or revalidation. Takes no coordination locks. */
    List<UserId> findActiveAdministratorIds();

    /** Reads and locks the current account in an active transaction until its completion. */
    Optional<UserAccount> lockById(UserId id, LockMode mode);

    /** Locks the current account and persists mutable state and email reservations in one transaction. */
    void update(UserAccount account);
}

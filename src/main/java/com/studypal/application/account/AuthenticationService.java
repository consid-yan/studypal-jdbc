package com.studypal.application.account;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.AccountLocks;
import com.studypal.application.access.Actor;
import com.studypal.application.account.port.PasswordHasher;
import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.TransactionManager;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.PasswordHash;
import com.studypal.domain.model.user.account.UserAccount;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static com.studypal.application.error.ApplicationErrorCode.INVALID_CREDENTIALS;
import static com.studypal.application.error.ApplicationErrorCode.UNAUTHENTICATED;
import static com.studypal.application.transaction.LockMode.SHARED;

public final class AuthenticationService {
    private final TransactionManager transactions;
    private final UserAccountRepository accounts;
    private final PasswordHasher passwords;
    private final AccountLocks accountLocks;

    public AuthenticationService(TransactionManager transactions, UserAccountRepository accounts,
                                 PasswordHasher passwords, AccessPolicy policy) {
        this.transactions = transactions;
        this.accounts = accounts;
        this.passwords = passwords;
        this.accountLocks = new AccountLocks(accounts, policy);
    }

    public AccountIdentity authenticate(String login, String password) {
        return authenticateSession(login, password).identity();
    }

    public record SessionIdentity(AccountIdentity identity, String credentialVersion) { }

    public SessionIdentity authenticateSession(String login, String password) {
        transactions.requireNoTransaction();
        UserAccount snapshot = findLogin(login).orElse(null);
        try {
            if (snapshot == null || snapshot.getStatus() != AccountStatus.ACTIVE) {
                if (snapshot != null) {
                    passwords.credentialVersion(snapshot.getPasswordHash());
                }
                passwords.verifyDummy(password);
                throw invalidCredentials();
            }
            if (!passwords.verify(password, snapshot.getPasswordHash())) {
                throw invalidCredentials();
            }
        } catch (DomainException invalidPassword) {
            throw invalidCredentials();
        }
        PasswordHash hash = snapshot.getPasswordHash();
        return transactions.inTransaction(() -> {
            UserAccount current = accounts.lockById(snapshot.getId(), SHARED)
                    .orElseThrow(AuthenticationService::invalidCredentials);
            if (current.getStatus() != AccountStatus.ACTIVE || !current.getPasswordHash().equals(hash)
                    || findLogin(login).filter(a -> a.getId().equals(current.getId())).isEmpty()) {
                throw invalidCredentials();
            }
            return new SessionIdentity(AccountIdentity.from(current), passwords.credentialVersion(hash));
        });
    }

    public AccountIdentity currentIdentity(Actor actor) {
        return transactions.inTransaction(() -> AccountIdentity.from(accountLocks.actor(actor)));
    }

    public Actor revalidateSession(UserId userId, String credentialVersion) {
        var actor = new Actor(userId);
        return transactions.inTransaction(() -> {
            UserAccount account = accountLocks.actor(actor);
            if (!passwords.credentialVersion(account.getPasswordHash()).equals(credentialVersion)) {
                throw new ApplicationException(UNAUTHENTICATED, "Authentication is required.");
            }
            return actor;
        });
    }

    private Optional<UserAccount> findLogin(String login) {
        if (login == null || login.isBlank() || !StandardCharsets.UTF_8.newEncoder().canEncode(login)) {
            return Optional.empty();
        }
        return accounts.findByLoginIdentifier(login);
    }

    private static ApplicationException invalidCredentials() {
        return new ApplicationException(INVALID_CREDENTIALS, "Invalid credentials.");
    }
}

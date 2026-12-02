package com.studypal.application.access;

import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.account.UserAccount;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import static com.studypal.application.error.ApplicationErrorCode.*;
import static com.studypal.application.transaction.LockMode.*;

/** Loads current accounts under the caller's transaction in the global lock order. */
public final class AccountLocks {
    private final UserAccountRepository accounts;
    private final AccessPolicy policy;

    public AccountLocks(UserAccountRepository accounts, AccessPolicy policy) {
        this.accounts = accounts;
        this.policy = policy;
    }

    public static UserId identity(Actor actor) {
        if (actor == null) {
            throw new ApplicationException(UNAUTHENTICATED, "Authentication is required.");
        }
        return actor.userId();
    }

    public UserAccount actor(Actor actor) {
        UserId id = identity(actor);
        UserAccount account = accounts.lockById(id, SHARED).orElseThrow(AccountLocks::unauthenticated);
        policy.requireActive(account);
        return account;
    }

    /** Preflights a caller before discovery or expensive work. Recheck under a lock before use. */
    public UserAccount activeSnapshot(Actor actor) {
        UserAccount account = accounts.findById(identity(actor)).orElseThrow(AccountLocks::unauthenticated);
        policy.requireActive(account);
        return account;
    }

    public Map<UserId, UserAccount> lock(Actor actor, Map<UserId, LockMode> required) {
        UserId actorId = identity(actor);
        Map<UserId, LockMode> ordered = new TreeMap<>(Comparator.comparingLong(UserId::value));
        ordered.putAll(required);
        ordered.putIfAbsent(actorId, SHARED);
        Map<UserId, UserAccount> locked = new LinkedHashMap<>();
        ordered.forEach((id, mode) -> locked.put(id, accounts.lockById(id, mode).orElseThrow(() ->
                id.equals(actorId) ? unauthenticated()
                        : new ApplicationException(RESOURCE_NOT_FOUND, "The account does not exist."))));
        policy.requireActive(locked.get(actorId));
        return locked;
    }

    private static ApplicationException unauthenticated() {
        return new ApplicationException(UNAUTHENTICATED, "Authentication is required.");
    }
}

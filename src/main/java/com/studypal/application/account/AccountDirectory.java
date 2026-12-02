package com.studypal.application.account;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.AccountLocks;
import com.studypal.application.access.Actor;
import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.account.query.AccountDirectoryQueries;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.TransactionManager;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.Role;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static com.studypal.application.error.ApplicationErrorCode.RESOURCE_NOT_FOUND;
import static com.studypal.application.validation.StorageLimits.varchar;

public final class AccountDirectory {
    private static final int PAGE_SIZE = 50;
    private final TransactionManager transactions;
    private final AccountLocks accounts;
    private final AccessPolicy policy;
    private final AccountDirectoryQueries queries;

    public AccountDirectory(TransactionManager transactions, UserAccountRepository accounts,
                            AccessPolicy policy, AccountDirectoryQueries queries) {
        this.transactions = transactions;
        this.accounts = new AccountLocks(accounts, policy);
        this.policy = policy;
        this.queries = queries;
    }

    public Page<AccountDirectoryQueries.Entry> accounts(Actor actor, Role role, AccountStatus status,
                                                        String keyword, UserId after) {
        return transactions.inTransaction(() -> {
            authorize(actor);
            String search = keyword == null || keyword.isBlank() ? null : varchar(keyword.strip(), 254, "Search");
            return page(queries.findAccounts(role, status, search, after, PAGE_SIZE + 1),
                    AccountDirectoryQueries.Entry::id);
        });
    }

    public AccountDirectoryQueries.Detail account(Actor actor, UserId id) {
        return transactions.inTransaction(() -> {
            authorize(actor);
            return queries.findAccount(id).orElseThrow(() ->
                    new ApplicationException(RESOURCE_NOT_FOUND, "The account does not exist."));
        });
    }

    /** Selection for administrator course creation and reassignment. Mutation checks still apply. */
    public Page<AccountDirectoryQueries.EligibleLecturer> eligibleLecturers(Actor actor, UserId after) {
        return transactions.inTransaction(() -> {
            authorize(actor);
            return page(queries.findEligibleLecturers(after, PAGE_SIZE + 1),
                    AccountDirectoryQueries.EligibleLecturer::id);
        });
    }

    private void authorize(Actor actor) {
        policy.requireRole(accounts.actor(actor), Role.ADMIN);
    }

    private static <T> Page<T> page(List<T> results, Function<T, UserId> id) {
        var entries = results.subList(0, Math.min(results.size(), PAGE_SIZE));
        return new Page<>(List.copyOf(entries),
                results.size() > PAGE_SIZE ? Optional.of(id.apply(entries.getLast())) : Optional.empty());
    }

    public record Page<T>(List<T> entries, Optional<UserId> nextAfter) {
        public Page {
            entries = List.copyOf(entries);
        }
    }
}

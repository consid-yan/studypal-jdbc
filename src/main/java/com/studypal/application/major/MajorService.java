package com.studypal.application.major;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.AccountLocks;
import com.studypal.application.access.Actor;
import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.major.port.MajorRepository;
import com.studypal.application.transaction.TransactionManager;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.student.Major;

import java.util.List;

import static com.studypal.application.error.ApplicationErrorCode.*;
import static com.studypal.application.validation.StorageLimits.nonblank;
import static com.studypal.application.validation.StorageLimits.varchar;

public final class MajorService {
    private final TransactionManager transactions;
    private final MajorRepository majors;
    private final AccessPolicy policy;
    private final AccountLocks accounts;

    public MajorService(TransactionManager transactions, UserAccountRepository accounts, MajorRepository majors,
                        AccessPolicy policy) {
        this.transactions = transactions;
        this.majors = majors;
        this.policy = policy;
        this.accounts = new AccountLocks(accounts, policy);
    }

    public Major create(Actor actor, String name) {
        return transactions.inTransaction(() -> {
            authorizeAdministration(actor);
            return majors.insert(varchar(nonblank(name, "Major name"), 100, "Major name"));
        });
    }

    public List<Major> list(Actor actor) {
        return transactions.inTransaction(() -> {
            accounts.actor(actor);
            return List.copyOf(majors.findAll());
        });
    }

    public List<Major> listForAdministration(Actor actor) {
        return transactions.inTransaction(() -> {
            authorizeAdministration(actor);
            return List.copyOf(majors.findAll());
        });
    }

    public Major get(Actor actor, MajorId id) {
        return transactions.inTransaction(() -> {
            accounts.actor(actor);
            return majors.findById(id).orElseThrow(MajorService::missing);
        });
    }

    public Major rename(Actor actor, MajorId id, String name) {
        return transactions.inTransaction(() -> {
            authorizeAdministration(actor);
            Major major = new Major(id, varchar(name, 100, "Major name"));
            majors.update(major);
            return major;
        });
    }

    public void remove(Actor actor, MajorId id) {
        transactions.inTransaction(() -> {
            authorizeAdministration(actor);
            if (majors.existsByStudentReference(id)) {
                throw new ApplicationException(CONFLICT, "The major is still referenced by a student.");
            }
            if (!majors.deleteById(id)) {
                throw missing();
            }
        });
    }

    private void authorizeAdministration(Actor actor) {
        policy.requireRole(accounts.actor(actor), Role.ADMIN);
    }

    private static ApplicationException missing() {
        return new ApplicationException(RESOURCE_NOT_FOUND, "The major does not exist.");
    }
}

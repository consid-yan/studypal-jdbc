package com.studypal.application.assignment;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.Actor;
import com.studypal.application.assignment.port.LearningStepRepository;
import com.studypal.application.assignment.port.LearningStepSuggestion;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.TransactionManager;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.LearningStepId;
import com.studypal.domain.model.assignment.LearningStep;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.model.user.account.Role;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.Consumer;

import static com.studypal.application.error.ApplicationErrorCode.RESOURCE_NOT_FOUND;
import static com.studypal.application.transaction.LockMode.*;
import static com.studypal.application.validation.StorageLimits.*;

public final class LearningStepService {
    private final TransactionManager transactions;
    private final AssignmentRecords records;
    private final LearningStepRepository steps;
    private final AccessPolicy policy;
    private final Clock clock;

    public LearningStepService(TransactionManager transactions, AssignmentRecords records,
                               LearningStepRepository steps, AccessPolicy policy, Clock clock) {
        this.transactions = transactions;
        this.records = records;
        this.steps = steps;
        this.policy = policy;
        this.clock = clock;
    }

    public record Details(String title, String description) { }

    public record Plan(Details details, Instant start, Instant end, String notes) { }

    public List<LearningStep> list(Actor actor, AssignmentProgressId progressId) {
        return transactions.inTransaction(() -> {
            var access = records.lockProgress(actor, progressId, SHARED);
            policy.requirePrivateStepOwner(access.actor(), access.progress());
            return List.copyOf(steps.findByAssignmentProgressId(progressId));
        });
    }

    public LearningStep create(Actor actor, AssignmentProgressId progressId, Details details,
                               Instant plannedStart, Instant plannedEnd) {
        return transactions.inTransaction(() -> {
            requireWritableOwner(actor, progressId);
            return insert(progressId, details, plannedStart, plannedEnd);
        });
    }

    public List<LearningStep> acceptSuggestions(Actor actor, AssignmentProgressId progressId,
                                                List<LearningStepSuggestion> selected) {
        return transactions.inTransaction(() -> {
            requireWritableOwner(actor, progressId);
            return List.copyOf(selected).stream()
                    .map(step -> insert(progressId, new Details(step.title(), step.description()), null, null))
                    .toList();
        });
    }

    public LearningStep create(Actor actor, AssignmentProgressId progressId, Plan plan) {
        return transactions.inTransaction(() -> {
            requireWritableOwner(actor, progressId);
            String notes = text(plan.notes(), "Private notes");
            var step = insert(progressId, plan.details(), plan.start(), plan.end());
            if (notes != null) {
                step.updateNotes(notes);
                steps.update(step);
            }
            return step;
        });
    }

    public LearningStep revise(Actor actor, AssignmentProgressId parent, LearningStepId id, Plan plan) {
        return change(actor, parent, id, step -> {
            step.reviseDetails(title(plan.details()), description(plan.details()));
            step.reschedule(retainPrecision(plan.start(), step.getPlannedStart().orElse(null)),
                    retainPrecision(plan.end(), step.getPlannedEnd().orElse(null)));
            step.updateNotes(text(plan.notes(), "Private notes"));
        });
    }

    private static Instant retainPrecision(Instant submitted, Instant existing) {
        return existing != null && existing.truncatedTo(ChronoUnit.MILLIS).equals(submitted) ? existing : micros(submitted);
    }

    public LearningStep changeStatus(Actor actor, AssignmentProgressId parent, LearningStepId id, ProgressStatus status) {
        return change(actor, parent, id, step -> {
            switch (status) {
                case IN_PROGRESS -> step.markInProgress();
                case BLOCKED -> step.markBlocked();
                case COMPLETED -> step.complete(micros(clock.instant()));
                case NOT_STARTED -> throw new DomainException(DomainErrorCode.INVALID_VALUE,
                        "A learning step cannot be reset to not started.");
            }
        });
    }

    public LearningStep revise(Actor actor, LearningStepId id, Details details) {
        return change(actor, id, step -> step.reviseDetails(title(details), description(details)));
    }

    public LearningStep reschedule(Actor actor, LearningStepId id, Instant plannedStart, Instant plannedEnd) {
        return change(actor, id, step -> step.reschedule(micros(plannedStart), micros(plannedEnd)));
    }

    public LearningStep updateNotes(Actor actor, LearningStepId id, String notes) {
        return change(actor, id, step -> step.updateNotes(text(notes, "Private notes")));
    }

    public LearningStep markInProgress(Actor actor, LearningStepId id) {
        return change(actor, id, LearningStep::markInProgress);
    }

    public LearningStep markBlocked(Actor actor, LearningStepId id) {
        return change(actor, id, LearningStep::markBlocked);
    }

    public LearningStep complete(Actor actor, LearningStepId id) {
        return change(actor, id, step -> step.complete(micros(clock.instant())));
    }

    public void delete(Actor actor, LearningStepId id) {
        delete(actor, null, id);
    }

    public void delete(Actor actor, AssignmentProgressId parent, LearningStepId id) {
        transactions.inTransaction(() -> {
            lockWritableStep(actor, parent, id);
            if (!steps.deleteById(id)) {
                throw missing();
            }
        });
    }

    private LearningStep change(Actor actor, LearningStepId id, Consumer<LearningStep> operation) {
        return change(actor, null, id, operation);
    }

    private LearningStep change(Actor actor, AssignmentProgressId parent, LearningStepId id,
                                Consumer<LearningStep> operation) {
        return transactions.inTransaction(() -> {
            LearningStep step = lockWritableStep(actor, parent, id);
            operation.accept(step);
            steps.update(step);
            return step;
        });
    }

    private LearningStep lockWritableStep(Actor actor, AssignmentProgressId expectedParent, LearningStepId id) {
        var account = records.lockActor(actor);
        policy.requireRole(account, Role.STUDENT);
        AssignmentProgressId parent = steps.findById(id).orElseThrow(LearningStepService::missing)
                .getAssignmentProgressId();
        if (expectedParent != null && !expectedParent.equals(parent)) {
            throw missing();
        }
        requireWritableOwner(records.lockProgress(account, parent, SHARED));
        return steps.lockById(id, EXCLUSIVE).filter(step -> step.getAssignmentProgressId().equals(parent))
                .orElseThrow(LearningStepService::missing);
    }

    private void requireWritableOwner(Actor actor, AssignmentProgressId progressId) {
        requireWritableOwner(records.lockProgress(actor, progressId, SHARED));
    }

    private void requireWritableOwner(AssignmentRecords.ProgressAccess access) {
        policy.requirePrivateStepOwner(access.actor(), access.progress());
        records.requireWritableProgress(access);
    }

    private LearningStep insert(AssignmentProgressId progressId, Details details, Instant start, Instant end) {
        return steps.insert(progressId, nonblank(title(details), "Learning step title"),
                description(details), micros(start), micros(end));
    }

    private static String title(Details details) {
        return varchar(details.title(), 200, "Learning step title");
    }

    private static String description(Details details) {
        return text(details.description(), "Description");
    }

    private static ApplicationException missing() {
        return new ApplicationException(RESOURCE_NOT_FOUND, "The learning step does not exist or is inaccessible.");
    }
}

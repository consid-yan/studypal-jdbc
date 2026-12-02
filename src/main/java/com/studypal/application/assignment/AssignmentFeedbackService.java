package com.studypal.application.assignment;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.Actor;
import com.studypal.application.assignment.port.AssignmentFeedbackRepository;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.TransactionManager;
import com.studypal.domain.id.AssignmentFeedbackId;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.AssignmentFeedback;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.Enrollment;
import com.studypal.domain.model.course.EnrollmentStatus;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;

import static com.studypal.application.error.ApplicationErrorCode.RESOURCE_NOT_FOUND;
import static com.studypal.application.transaction.LockMode.*;
import static com.studypal.application.validation.StorageLimits.*;

public final class AssignmentFeedbackService {
    private final TransactionManager transactions;
    private final AssignmentRecords records;
    private final AssignmentFeedbackRepository feedback;
    private final AccessPolicy policy;
    private final Clock clock;

    public AssignmentFeedbackService(TransactionManager transactions, AssignmentRecords records,
                                     AssignmentFeedbackRepository feedback, AccessPolicy policy, Clock clock) {
        this.transactions = transactions;
        this.records = records;
        this.feedback = feedback;
        this.policy = policy;
        this.clock = clock;
    }

    public AssignmentFeedback create(Actor actor, AssignmentProgressId progressId, String content) {
        return transactions.inTransaction(() -> {
            var access = records.lockProgress(actor, progressId, SHARED);
            records.requireCourseStaff(access);
            records.requireWritableProgress(access);
            return feedback.insert(progressId, access.actor().getId(), text(nonblank(content, "Feedback"), "Feedback"),
                    micros(clock.instant()));
        });
    }

    public List<AssignmentFeedback> listForStudent(Actor actor, AssignmentProgressId progressId) {
        return transactions.inTransaction(() -> {
            var access = records.lockProgress(actor, progressId, SHARED);
            records.requireProgressOwner(access);
            return List.copyOf(feedback.findByAssignmentProgressId(progressId));
        });
    }

    public List<AssignmentFeedback> listForProgress(Actor actor, AssignmentProgressId progressId) {
        return transactions.inTransaction(() -> {
            var access = records.lockProgress(actor, progressId, SHARED);
            records.requireFeedbackRead(access);
            return List.copyOf(feedback.findByAssignmentProgressId(progressId));
        });
    }

    public record TeachingFeedback(AssignmentId assignmentId, String assignmentTitle, String studentName,
                                   boolean writable, List<FeedbackEntry> entries) {
        public TeachingFeedback {
            entries = List.copyOf(entries);
        }
    }

    public record FeedbackEntry(AssignmentFeedbackId id, String authorName, String content,
                                Instant createdAt, Instant updatedAt, boolean editable) { }

    public TeachingFeedback inspectForTeaching(Actor actor, AssignmentProgressId progressId) {
        return transactions.inTransaction(() -> {
            var access = records.lockProgress(actor, progressId, SHARED);
            var enrollment = records.targetEnrollment(access);
            records.requireTeachingFeedbackRead(access, enrollment);
            boolean writable = access.course().getStatus() == CourseStatus.ACTIVE
                    && access.assignment().getStatus() == AssignmentStatus.PUBLISHED
                    && enrollment.map(Enrollment::status).orElse(null) == EnrollmentStatus.ACTIVE;
            return new TeachingFeedback(access.assignment().getId(), access.assignment().getTitle(),
                    records.displayName(access.progress().getStudentId()), writable,
                    entries(progressId, writable ? access.actor().getId() : null));
        });
    }

    /** A student can read only feedback on their own progress, including historical progress. */
    public List<FeedbackEntry> inspectForStudent(Actor actor, AssignmentId assignmentId) {
        try {
            return transactions.inTransaction(() -> {
                var access = records.lockOwnProgress(actor, assignmentId);
                return entries(access.progress().getId(), null);
            });
        } catch (ApplicationException failure) {
            if (failure.code() != RESOURCE_NOT_FOUND) {
                throw failure;
            }
            return List.of();
        }
    }

    private List<FeedbackEntry> entries(AssignmentProgressId progressId, UserId editor) {
        var names = new HashMap<UserId, String>();
        return feedback.findByAssignmentProgressId(progressId).stream().map(item ->
                new FeedbackEntry(item.getId(), names.computeIfAbsent(item.getAuthorId(), records::displayName),
                        item.getContent(), item.getCreatedAt(), item.getUpdatedAt().orElse(null),
                        item.getAuthorId().equals(editor))).toList();
    }

    public List<AssignmentFeedback> listAuthored(Actor actor, AssignmentProgressId progressId) {
        return transactions.inTransaction(() -> {
            var access = records.lockProgress(actor, progressId, SHARED);
            records.requireCourseStaff(access);
            records.requireFeedbackRead(access);
            return feedback.findByAssignmentProgressId(progressId).stream()
                    .filter(comment -> comment.getAuthorId().equals(access.actor().getId())).toList();
        });
    }

    public AssignmentFeedback revise(Actor actor, AssignmentFeedbackId id, String content) {
        return revise(actor, null, id, content);
    }

    public AssignmentFeedback revise(Actor actor, AssignmentProgressId progressId, AssignmentFeedbackId id,
                                     String content) {
        return transactions.inTransaction(() -> {
            AssignmentFeedback comment = lockWritableFeedback(actor, progressId, id);
            comment.reviseContent(text(content, "Feedback"), micros(clock.instant()));
            feedback.update(comment);
            return comment;
        });
    }

    public void delete(Actor actor, AssignmentFeedbackId id) {
        delete(actor, null, id);
    }

    public void delete(Actor actor, AssignmentProgressId progressId, AssignmentFeedbackId id) {
        transactions.inTransaction(() -> {
            lockWritableFeedback(actor, progressId, id);
            if (!feedback.deleteById(id)) {
                throw missing();
            }
        });
    }

    private AssignmentFeedback lockWritableFeedback(Actor actor, AssignmentProgressId expectedParent,
                                                    AssignmentFeedbackId id) {
        var account = records.lockActor(actor);
        AssignmentProgressId parent = feedback.findById(id).orElseThrow(AssignmentFeedbackService::missing)
                .getAssignmentProgressId();
        if (expectedParent != null && !expectedParent.equals(parent)) {
            throw missing();
        }
        var access = records.lockProgress(account, parent, SHARED);
        records.requireCourseStaff(access);
        records.requireWritableProgress(access);
        AssignmentFeedback comment = feedback.lockById(id, EXCLUSIVE)
                .filter(item -> item.getAssignmentProgressId().equals(parent))
                .orElseThrow(AssignmentFeedbackService::missing);
        policy.requireFeedbackAuthor(access.actor(), comment);
        return comment;
    }

    private static ApplicationException missing() {
        return new ApplicationException(RESOURCE_NOT_FOUND, "The feedback does not exist or is inaccessible.");
    }
}

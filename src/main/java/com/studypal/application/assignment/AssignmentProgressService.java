package com.studypal.application.assignment;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.Actor;
import com.studypal.application.assignment.port.AssignmentProgressRepository;
import com.studypal.application.transaction.TransactionManager;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.model.assignment.AssignmentProgress;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.Enrollment;
import com.studypal.domain.model.course.EnrollmentStatus;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.function.BiConsumer;

import static com.studypal.application.transaction.LockMode.*;
import static com.studypal.application.validation.StorageLimits.*;

public final class AssignmentProgressService {
    private final TransactionManager transactions;
    private final AssignmentRecords records;
    private final AssignmentProgressRepository progress;
    private final AccessPolicy policy;
    private final Clock clock;

    public AssignmentProgressService(TransactionManager transactions, AssignmentRecords records,
                                     AssignmentProgressRepository progress, AccessPolicy policy, Clock clock) {
        this.transactions = transactions;
        this.records = records;
        this.progress = progress;
        this.policy = policy;
        this.clock = clock;
    }

    public record StudentProgress(AssignmentProgress progress, boolean overdue) { }

    public record LearningRecord(AssignmentId assignmentId, AssignmentProgressId progressId, CourseId courseId,
                                 String courseName, String courseCode, String title, String description,
                                 Instant deadline, ImportanceLevel importance, AssignmentStatus assignmentStatus,
                                 CourseStatus courseStatus, EnrollmentStatus enrollmentStatus, ProgressStatus status,
                                 Instant completedAt, String notes, String blockerReason, boolean overdue) {
        public boolean writable() {
            return courseStatus == CourseStatus.ACTIVE && enrollmentStatus == EnrollmentStatus.ACTIVE
                    && assignmentStatus == AssignmentStatus.PUBLISHED;
        }
    }

    public LearningRecord learningRecord(Actor actor, AssignmentId id) {
        return transactions.inTransaction(() -> {
            var access = records.personalRecord(actor, id);
            var course = access.course();
            var assignment = access.assignment();
            var progress = access.progress();
            return new LearningRecord(id, progress.getId(), course.getId(), course.getName(), course.getCode().value(),
                    assignment.getTitle(), assignment.getDescription().orElse(null), assignment.getDeadline(),
                    assignment.getImportance(), assignment.getStatus(), course.getStatus(),
                    records.targetEnrollment(access).map(Enrollment::status).orElse(null), progress.getStatus(),
                    progress.getCompletedAt().orElse(null), progress.getNotes().orElse(null),
                    progress.getBlockerReason().orElse(null), progress.isOverdue(assignment, now()));
        });
    }

    public record TeachingProgress(AssignmentProgressId id, AssignmentId assignmentId, UserId studentId,
                                   ProgressStatus status, Optional<String> blockerReason,
                                   Optional<Instant> completedAt, boolean overdue) { }

    public StudentProgress getOwn(Actor actor, AssignmentId assignmentId) {
        return transactions.inTransaction(() -> view(records.lockOwnProgress(actor, assignmentId), now()));
    }

    public StudentProgress getOwn(Actor actor, AssignmentProgressId id) {
        return transactions.inTransaction(() -> {
            var access = records.lockProgress(actor, id, SHARED);
            records.requireProgressOwner(access);
            return view(access, now());
        });
    }

    public TeachingProgress inspectForTeaching(Actor actor, AssignmentProgressId id) {
        return transactions.inTransaction(() -> {
            var access = records.lockProgress(actor, id, SHARED);
            records.requireCourseStaff(access);
            policy.requirePublished(access.assignment());
            records.requireActiveTargetEnrollment(access);
            AssignmentProgress p = access.progress();
            return new TeachingProgress(p.getId(), p.getAssignmentId(), p.getStudentId(), p.getStatus(),
                    p.getBlockerReason(), p.getCompletedAt(), p.isOverdue(access.assignment(), now()));
        });
    }

    public StudentProgress updateNotes(Actor actor, AssignmentProgressId id, String notes) {
        return change(actor, id, (p, time) -> p.updateNotes(text(notes, "Private notes")));
    }

    public StudentProgress markInProgress(Actor actor, AssignmentProgressId id) {
        return change(actor, id, (p, time) -> p.markInProgress());
    }

    public StudentProgress reportBlocker(Actor actor, AssignmentProgressId id, String reason) {
        return change(actor, id, (p, time) -> p.reportBlocker(text(reason, "Blocker reason")));
    }

    public StudentProgress complete(Actor actor, AssignmentProgressId id) {
        return change(actor, id, AssignmentProgress::complete);
    }

    private StudentProgress change(Actor actor, AssignmentProgressId id,
                                   BiConsumer<AssignmentProgress, Instant> operation) {
        return transactions.inTransaction(() -> {
            var access = records.lockProgress(actor, id, EXCLUSIVE);
            records.requireProgressOwner(access);
            records.requireWritableProgress(access);
            Instant now = now();
            operation.accept(access.progress(), now);
            progress.update(access.progress());
            return view(access, now);
        });
    }

    private StudentProgress view(AssignmentRecords.ProgressAccess access, Instant now) {
        return new StudentProgress(access.progress(), access.progress().isOverdue(access.assignment(), now));
    }

    private Instant now() {
        return micros(clock.instant());
    }
}

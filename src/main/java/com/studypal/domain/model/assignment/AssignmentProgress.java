package com.studypal.domain.model.assignment;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.UserId;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public final class AssignmentProgress {
    private final AssignmentProgressId id;
    private final AssignmentId assignmentId;
    private final UserId studentId;

    private ProgressStatus status;
    private Instant completedAt;
    private String notes;
    private String blockerReason;

    public AssignmentProgress(AssignmentProgressId id, AssignmentId assignmentId, UserId studentId) {
        this(id, assignmentId, studentId, ProgressStatus.NOT_STARTED, null, null, null);
    }

    public AssignmentProgress(AssignmentProgressId id, AssignmentId assignmentId, UserId studentId,
                              ProgressStatus status, Instant completedAt, String notes, String blockerReason) {
        this.id = Objects.requireNonNull(id, "id");
        this.assignmentId = Objects.requireNonNull(assignmentId, "assignmentId");
        this.studentId = Objects.requireNonNull(studentId, "studentId");
        this.status = Objects.requireNonNull(status, "status");
        if (status.isCompleted() == (completedAt == null)) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE,
                    "A completion time is required exactly when progress is completed");
        }
        if (!status.needsAttention() && blockerReason != null) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Only blocked progress can have a blocker reason");
        }
        this.completedAt = completedAt;
        this.notes = notes;
        this.blockerReason = blockerReason;
    }

    public AssignmentProgressId getId() {
        return id;
    }

    public AssignmentId getAssignmentId() {
        return assignmentId;
    }

    public UserId getStudentId() {
        return studentId;
    }

    public ProgressStatus getStatus() {
        return status;
    }

    public Optional<Instant> getCompletedAt() {
        return Optional.ofNullable(completedAt);
    }

    /** Personal notes intended for the student who owns this progress. */
    public Optional<String> getNotes() {
        return Optional.ofNullable(notes);
    }

    /** The reason the student reports to the responsible lecturer. */
    public Optional<String> getBlockerReason() {
        return Optional.ofNullable(blockerReason);
    }

    public void updateNotes(String notes) {
        this.notes = notes;
    }

    /** Starts or resumes work, including reopening a completed assignment. */
    public void markInProgress() {
        status = ProgressStatus.IN_PROGRESS;
        completedAt = null;
        blockerReason = null;
    }

    public void reportBlocker(String reason) {
        status = ProgressStatus.BLOCKED;
        completedAt = null;
        blockerReason = reason;
    }

    public void complete(Instant completedAt) {
        if (status.isCompleted()) {
            return;
        }
        this.completedAt = Objects.requireNonNull(completedAt, "completedAt");
        status = ProgressStatus.COMPLETED;
        blockerReason = null;
    }

    public boolean isOverdue(Assignment assignment, Instant now) {
        Objects.requireNonNull(assignment, "assignment");
        Objects.requireNonNull(now, "now");
        if (!assignmentId.equals(assignment.getId())) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Progress belongs to a different assignment");
        }
        return isOverdue(assignment.getDeadline(), completedAt, now);
    }

    public static boolean isOverdue(Instant deadline, Instant completedAt, Instant now) {
        return (completedAt == null ? now : completedAt).isAfter(deadline);
    }
}

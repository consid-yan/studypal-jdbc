package com.studypal.domain.model.assignment;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.LearningStepId;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** A private planning step owned by the student through their assignment progress. */
public final class LearningStep {
    private final LearningStepId id;
    private final AssignmentProgressId assignmentProgressId;

    private String title;
    private String description;

    private Instant plannedStart;
    private Instant plannedEnd;
    private ProgressStatus status;
    private Instant completedAt;
    private String notes;

    public LearningStep(LearningStepId id, AssignmentProgressId assignmentProgressId, String title,
                        String description, Instant plannedStart, Instant plannedEnd) {
        this(id, assignmentProgressId, title, description, plannedStart, plannedEnd,
                ProgressStatus.NOT_STARTED, null, null);
    }

    public LearningStep(LearningStepId id, AssignmentProgressId assignmentProgressId, String title,
                        String description, Instant plannedStart, Instant plannedEnd,
                        ProgressStatus status, Instant completedAt, String notes) {
        this.id = Objects.requireNonNull(id, "id");
        this.assignmentProgressId = Objects.requireNonNull(assignmentProgressId, "assignmentProgressId");
        this.status = Objects.requireNonNull(status, "status");
        if (status.isCompleted() == (completedAt == null)) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE,
                    "A completion time is required exactly when the step is completed");
        }
        reviseDetails(title, description);
        reschedule(plannedStart, plannedEnd);
        this.completedAt = completedAt;
        this.notes = notes;
    }

    public LearningStepId getId() {
        return id;
    }

    public AssignmentProgressId getAssignmentProgressId() {
        return assignmentProgressId;
    }

    public String getTitle() {
        return title;
    }

    public Optional<String> getDescription() {
        return Optional.ofNullable(description);
    }

    public Optional<Instant> getPlannedStart() {
        return Optional.ofNullable(plannedStart);
    }

    public Optional<Instant> getPlannedEnd() {
        return Optional.ofNullable(plannedEnd);
    }

    public ProgressStatus getStatus() {
        return status;
    }

    public Optional<Instant> getCompletedAt() {
        return Optional.ofNullable(completedAt);
    }

    public Optional<String> getNotes() {
        return Optional.ofNullable(notes);
    }

    public void reviseDetails(String title, String description) {
        if (title == null || title.isBlank()) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Learning step title must not be blank");
        }
        this.title = title;
        this.description = description;
    }

    public void reschedule(Instant plannedStart, Instant plannedEnd) {
        if (plannedStart != null && plannedEnd != null && !plannedEnd.isAfter(plannedStart)) {
            throw new DomainException(DomainErrorCode.INVALID_TIME_RANGE, "Planned end must be later than planned start");
        }
        this.plannedStart = plannedStart;
        this.plannedEnd = plannedEnd;
    }

    public void updateNotes(String notes) {
        this.notes = notes;
    }

    /** Starts or resumes work, including reopening a completed step. */
    public void markInProgress() {
        status = ProgressStatus.IN_PROGRESS;
        completedAt = null;
    }

    public void markBlocked() {
        status = ProgressStatus.BLOCKED;
        completedAt = null;
    }

    public void complete(Instant completedAt) {
        if (status.isCompleted()) {
            return;
        }
        this.completedAt = Objects.requireNonNull(completedAt, "completedAt");
        status = ProgressStatus.COMPLETED;
    }
}

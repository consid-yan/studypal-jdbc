package com.studypal.domain.model.assignment;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public final class Assignment {
    private final AssignmentId id;
    private final CourseId courseId;
    private final UserId creatorId;

    private String title;
    private String description;
    private Instant deadline;
    private ImportanceLevel importance;
    private AssignmentStatus status;

    private final Instant createdAt;

    public Assignment(AssignmentId id, CourseId courseId, UserId creatorId, String title,
                      String description, Instant deadline, ImportanceLevel importance, Instant createdAt) {
        this(id, courseId, creatorId, title, description, deadline, importance, AssignmentStatus.DRAFT, createdAt);
    }

    public Assignment(AssignmentId id, CourseId courseId, UserId creatorId, String title,
                      String description, Instant deadline, ImportanceLevel importance,
                      AssignmentStatus status, Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.courseId = Objects.requireNonNull(courseId, "courseId");
        this.creatorId = Objects.requireNonNull(creatorId, "creatorId");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.status = Objects.requireNonNull(status, "status");
        applyRequirements(title, description, deadline, importance);
    }

    public AssignmentId getId() {
        return id;
    }

    public CourseId getCourseId() {
        return courseId;
    }

    public UserId getCreatorId() {
        return creatorId;
    }

    public String getTitle() {
        return title;
    }

    public Optional<String> getDescription() {
        return Optional.ofNullable(description);
    }

    public Instant getDeadline() {
        return deadline;
    }

    public ImportanceLevel getImportance() {
        return importance;
    }

    public AssignmentStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void reviseRequirements(String title, String description, Instant deadline, ImportanceLevel importance) {
        requireNotCancelled();
        Objects.requireNonNull(deadline, "deadline");
        if (status == AssignmentStatus.PUBLISHED && deadline.isBefore(this.deadline)) {
            throw new DomainException(DomainErrorCode.INVALID_TIME_RANGE,
                    "A published assignment's deadline cannot be moved earlier");
        }
        applyRequirements(title, description, deadline, importance);
    }

    public void publish() {
        if (status != AssignmentStatus.DRAFT) {
            throw new DomainException(DomainErrorCode.INVALID_STATE_TRANSITION, "Only draft assignments can be published");
        }
        status = AssignmentStatus.PUBLISHED;
    }

    public void cancel() {
        if (status != AssignmentStatus.PUBLISHED) {
            throw new DomainException(DomainErrorCode.INVALID_STATE_TRANSITION,
                    "Only published assignments can be cancelled");
        }
        status = AssignmentStatus.CANCELLED;
    }

    private void applyRequirements(String title, String description, Instant deadline, ImportanceLevel importance) {
        if (title == null || title.isBlank()) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Assignment title must not be blank");
        }
        Objects.requireNonNull(deadline, "deadline");
        Objects.requireNonNull(importance, "importance");

        this.title = title;
        this.description = description;
        this.deadline = deadline;
        this.importance = importance;
    }

    private void requireNotCancelled() {
        if (status == AssignmentStatus.CANCELLED) {
            throw new DomainException(DomainErrorCode.INVALID_STATE_TRANSITION, "Assignment is already cancelled");
        }
    }
}

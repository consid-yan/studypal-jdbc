package com.studypal.domain.model.assignment;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentFeedbackId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.UserId;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public final class AssignmentFeedback {
    private final AssignmentFeedbackId id;
    private final AssignmentProgressId assignmentProgressId;
    private final UserId authorId;

    private String content;

    private final Instant createdAt;
    private Instant updatedAt;

    public AssignmentFeedback(AssignmentFeedbackId id, AssignmentProgressId assignmentProgressId,
                              UserId authorId, String content, Instant createdAt) {
        this(id, assignmentProgressId, authorId, content, createdAt, null);
    }

    public AssignmentFeedback(AssignmentFeedbackId id, AssignmentProgressId assignmentProgressId,
                              UserId authorId, String content, Instant createdAt, Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.assignmentProgressId = Objects.requireNonNull(assignmentProgressId, "assignmentProgressId");
        this.authorId = Objects.requireNonNull(authorId, "authorId");
        this.content = requireContent(content);
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        if (updatedAt != null) {
            validateUpdateTime(updatedAt);
        }
        this.updatedAt = updatedAt;
    }

    public AssignmentFeedbackId getId() {
        return id;
    }

    public AssignmentProgressId getAssignmentProgressId() {
        return assignmentProgressId;
    }

    public UserId getAuthorId() {
        return authorId;
    }

    public String getContent() {
        return content;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Optional<Instant> getUpdatedAt() {
        return Optional.ofNullable(updatedAt);
    }

    public void reviseContent(String content, Instant updatedAt) {
        validateUpdateTime(updatedAt);
        this.content = requireContent(content);
        this.updatedAt = updatedAt;
    }

    private void validateUpdateTime(Instant updatedAt) {
        if (updatedAt == null) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "A feedback revision time is required");
        }
        Instant latestTimestamp = this.updatedAt == null ? createdAt : this.updatedAt;
        if (updatedAt.isBefore(latestTimestamp)) {
            throw new DomainException(DomainErrorCode.INVALID_TIME_RANGE,
                    "Revision time cannot precede the creation time or the last revision");
        }
    }

    private static String requireContent(String content) {
        if (content == null || content.isBlank()) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Feedback content must not be blank");
        }
        return content;
    }
}

package com.studypal.domain.model.course;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public final class Course {
    private final CourseId id;
    private final CourseCode code;

    private UserId lecturerId;
    private String name;
    private Semester semester;
    private String description;
    private CourseStatus status;

    private InvitationCode invitationCode;
    private Instant invitationExpiresAt;

    private final Instant createdAt;
    private Instant archivedAt;

    public Course(CourseId id, CourseCode code, UserId lecturerId, String name,
                  Semester semester, String description, Instant createdAt) {
        this(id, code, lecturerId, name, semester, description, CourseStatus.ACTIVE,
                null, null, createdAt, null);
    }

    public Course(CourseId id, CourseCode code, UserId lecturerId, String name,
                  Semester semester, String description, CourseStatus status,
                  InvitationCode invitationCode, Instant invitationExpiresAt,
                  Instant createdAt, Instant archivedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.code = Objects.requireNonNull(code, "code");
        this.lecturerId = Objects.requireNonNull(lecturerId, "lecturerId");
        this.name = requireName(name);
        this.semester = Objects.requireNonNull(semester, "semester");
        this.description = description;
        this.status = Objects.requireNonNull(status, "status");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        if ((status == CourseStatus.ARCHIVED) == (archivedAt == null)) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE,
                    "An archive time is required exactly when the course is archived");
        }
        if ((invitationCode == null && invitationExpiresAt != null)
                || (status == CourseStatus.ARCHIVED && invitationCode != null)) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE,
                    "An expiration requires an invitation code, and only active courses can have an invitation");
        }
        this.invitationCode = invitationCode;
        this.invitationExpiresAt = invitationExpiresAt;
        this.archivedAt = archivedAt;
    }

    public CourseId getId() {
        return id;
    }

    public CourseCode getCode() {
        return code;
    }

    public UserId getLecturerId() {
        return lecturerId;
    }

    public String getName() {
        return name;
    }

    public Semester getSemester() {
        return semester;
    }

    public Optional<String> getDescription() {
        return Optional.ofNullable(description);
    }

    public CourseStatus getStatus() {
        return status;
    }

    public Optional<InvitationCode> getInvitationCode() {
        return Optional.ofNullable(invitationCode);
    }

    public Optional<Instant> getInvitationExpiresAt() {
        return Optional.ofNullable(invitationExpiresAt);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Optional<Instant> getArchivedAt() {
        return Optional.ofNullable(archivedAt);
    }

    public void reassignLecturer(UserId lecturerId) {
        requireActive();
        this.lecturerId = Objects.requireNonNull(lecturerId, "lecturerId");
    }

    public void rename(String name) {
        requireActive();
        this.name = requireName(name);
    }

    public void reschedule(Semester semester) {
        requireActive();
        this.semester = Objects.requireNonNull(semester, "semester");
    }

    public void updateDescription(String description) {
        requireActive();
        this.description = description;
    }

    public void setInvitationCode(InvitationCode code, Instant expiresAt) {
        requireActive();
        if (invitationCode != null) {
            throw new DomainException(DomainErrorCode.INVALID_STATE_TRANSITION,
                    "An invitation code is already set");
        }
        updateInvitation(code, expiresAt);
    }

    public void replaceInvitationCode(InvitationCode code, Instant expiresAt) {
        requireActive();
        if (invitationCode == null) {
            throw new DomainException(DomainErrorCode.INVALID_STATE_TRANSITION,
                    "No invitation code is set");
        }
        updateInvitation(code, expiresAt);
    }

    public void revokeInvitationCode() {
        requireActive();
        clearInvitation();
    }

    public boolean hasValidInvitation(Instant now) {
        Objects.requireNonNull(now, "now");
        return status == CourseStatus.ACTIVE && invitationCode != null
                && (invitationExpiresAt == null || now.isBefore(invitationExpiresAt));
    }

    public void archive(Instant archivedAt) {
        requireActive();
        if (archivedAt == null) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "An archive time is required");
        }
        status = CourseStatus.ARCHIVED;
        this.archivedAt = archivedAt;
        clearInvitation();
    }

    private void requireActive() {
        if (status != CourseStatus.ACTIVE) {
            throw new DomainException(DomainErrorCode.INVALID_STATE_TRANSITION, "Only active courses can be modified");
        }
    }

    private void updateInvitation(InvitationCode code, Instant expiresAt) {
        if (code == null) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "An invitation code is required");
        }
        invitationCode = code;
        invitationExpiresAt = expiresAt;
    }

    private void clearInvitation() {
        invitationCode = null;
        invitationExpiresAt = null;
    }

    private static String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Course name must not be blank");
        }
        return name;
    }
}

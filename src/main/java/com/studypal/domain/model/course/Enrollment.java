package com.studypal.domain.model.course;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.EnrollmentId;
import com.studypal.domain.id.UserId;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public final class Enrollment {
    private final EnrollmentId id;
    private final CourseId courseId;
    private final UserId studentId;

    private EnrollmentStatus status;

    private final Instant enrolledAt;
    private Instant deactivatedAt;

    public Enrollment(EnrollmentId id, CourseId courseId, UserId studentId, Instant enrolledAt) {
        this(id, courseId, studentId, EnrollmentStatus.ACTIVE, enrolledAt, null);
    }

    public Enrollment(EnrollmentId id, CourseId courseId, UserId studentId,
                      EnrollmentStatus status, Instant enrolledAt, Instant deactivatedAt) {
        Objects.requireNonNull(status, "status");
        validateTimestamps(status, enrolledAt, deactivatedAt);
        this.id = Objects.requireNonNull(id, "id");
        this.courseId = Objects.requireNonNull(courseId, "courseId");
        this.studentId = Objects.requireNonNull(studentId, "studentId");
        this.status = status;
        this.enrolledAt = enrolledAt;
        this.deactivatedAt = deactivatedAt;
    }

    public EnrollmentId id() {
        return id;
    }

    public CourseId courseId() {
        return courseId;
    }

    public UserId studentId() {
        return studentId;
    }

    public EnrollmentStatus status() {
        return status;
    }

    public Instant enrolledAt() {
        return enrolledAt;
    }

    public Optional<Instant> deactivatedAt() {
        return Optional.ofNullable(deactivatedAt);
    }

    public void withdraw(Instant withdrawnAt) {
        deactivate(EnrollmentStatus.WITHDRAWN, withdrawnAt);
    }

    public void remove(Instant removedAt) {
        deactivate(EnrollmentStatus.REMOVED, removedAt);
    }

    public void rejoin() {
        reactivate(EnrollmentStatus.WITHDRAWN);
    }

    public void reinstate() {
        reactivate(EnrollmentStatus.REMOVED);
    }

    private void deactivate(EnrollmentStatus newStatus, Instant deactivatedAt) {
        requireStatus(EnrollmentStatus.ACTIVE);
        validateTimestamps(newStatus, enrolledAt, deactivatedAt);
        status = newStatus;
        this.deactivatedAt = deactivatedAt;
    }

    private void reactivate(EnrollmentStatus previousStatus) {
        requireStatus(previousStatus);
        status = EnrollmentStatus.ACTIVE;
        deactivatedAt = null;
    }

    private static void validateTimestamps(EnrollmentStatus status, Instant enrolledAt, Instant deactivatedAt) {
        if (enrolledAt == null) {
            throw new DomainException(DomainErrorCode.INVALID_TIME_RANGE, "An enrollment time is required");
        }
        if ((status == EnrollmentStatus.ACTIVE) != (deactivatedAt == null)) {
            throw new DomainException(DomainErrorCode.INVALID_TIME_RANGE,
                    "A deactivation time is required exactly when the enrollment is inactive");
        }
        if (deactivatedAt != null && deactivatedAt.isBefore(enrolledAt)) {
            throw new DomainException(DomainErrorCode.INVALID_TIME_RANGE,
                    "Deactivation time must be at or after enrollment time");
        }
    }

    private void requireStatus(EnrollmentStatus expected) {
        if (status != expected) {
            throw new DomainException(DomainErrorCode.INVALID_STATE_TRANSITION,
                    "Expected " + expected + " enrollment, but was " + status);
        }
    }
}

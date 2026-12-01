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

    private final Instant createdAt;

    public Course(CourseId id, CourseCode code, UserId lecturerId, String name,
                  Semester semester, String description, Instant createdAt) {
        this(id, code, lecturerId, name, semester, description, CourseStatus.ACTIVE, createdAt);
    }

    public Course(CourseId id, CourseCode code, UserId lecturerId, String name,
                  Semester semester, String description, CourseStatus status, Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.code = Objects.requireNonNull(code, "code");
        this.lecturerId = Objects.requireNonNull(lecturerId, "lecturerId");
        this.name = requireName(name);
        this.semester = Objects.requireNonNull(semester, "semester");
        this.description = description;
        this.status = Objects.requireNonNull(status, "status");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void reassignLecturer(UserId lecturerId) {
        this.lecturerId = Objects.requireNonNull(lecturerId, "lecturerId");
    }

    public void rename(String name) {
        this.name = requireName(name);
    }

    public void reschedule(Semester semester) {
        this.semester = Objects.requireNonNull(semester, "semester");
    }

    public void updateDescription(String description) {
        this.description = description;
    }

    public void archive() {
        if (status != CourseStatus.ACTIVE) {
            throw new DomainException(DomainErrorCode.INVALID_STATE_TRANSITION, "Only active courses can be archived");
        }
        status = CourseStatus.ARCHIVED;
    }

    private static String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Course name must not be blank");
        }
        return name;
    }
}

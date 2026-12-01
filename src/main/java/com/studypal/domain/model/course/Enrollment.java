package com.studypal.domain.model.course;

import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.EnrollmentId;
import com.studypal.domain.id.UserId;

import java.time.Instant;
import java.util.Objects;

public record Enrollment(EnrollmentId id, CourseId courseId, UserId studentId, Instant enrolledAt) {
    public Enrollment {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(courseId, "courseId");
        Objects.requireNonNull(studentId, "studentId");
        Objects.requireNonNull(enrolledAt, "enrolledAt");
    }
}

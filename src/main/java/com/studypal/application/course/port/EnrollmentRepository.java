package com.studypal.application.course.port;

import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.EnrollmentId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.Enrollment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Membership writes require the application's exclusive lock on the course. */
public interface EnrollmentRepository {
    /** Inserts a newly active course/student pair with a generated enrollment ID. */
    Enrollment insert(CourseId courseId, UserId studentId, Instant enrolledAt);

    Optional<Enrollment> findById(EnrollmentId id);

    /** Finds the original enrollment regardless of its current status. */
    Optional<Enrollment> findByCourseIdAndStudentId(CourseId courseId, UserId studentId);

    List<Enrollment> findActiveByCourseId(CourseId courseId);

    List<Enrollment> findByStudentId(UserId studentId);

    boolean existsActiveByCourseIdAndStudentId(CourseId courseId, UserId studentId);

    /** Persists status and deactivation time, including reactivation of the original enrollment. */
    void update(Enrollment enrollment);
}

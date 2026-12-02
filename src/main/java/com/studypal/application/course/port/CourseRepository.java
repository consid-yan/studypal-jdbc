package com.studypal.application.course.port;

import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.InvitationCode;
import com.studypal.domain.model.course.Semester;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CourseRepository {
    /** Inserts an active course with a generated ID and no invitation. The description may be null. */
    Course insert(CourseCode code, UserId lecturerId, String name, Semester semester,
                  String description, Instant createdAt);

    Optional<Course> findById(CourseId id);

    /** Reads and locks the current course in an active transaction until its completion. */
    Optional<Course> lockById(CourseId id, LockMode mode);

    /** A course code can identify multiple course instances. */
    List<Course> findByCode(CourseCode code);

    List<Course> findByLecturerId(UserId lecturerId);

    List<Course> findActiveByLecturerId(UserId lecturerId);

    /**
     * Resolves the stored code by case-sensitive equality, including expired invitations.
     * Enrollment must lock the returned course and revalidate its current code and expiration.
     */
    Optional<CourseId> findByInvitationCode(InvitationCode code);

    /** Checks the globally unique stored invitation code, including expired invitations. */
    boolean existsByInvitationCode(InvitationCode code);

    /** Persists lecturer, name, semester, description, lifecycle, invitation and archive fields. */
    void update(Course course);
}

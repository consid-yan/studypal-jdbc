package com.studypal.application.course;

import com.studypal.application.course.port.CourseRepository;
import com.studypal.application.course.port.EnrollmentRepository;
import com.studypal.application.course.port.TeachingAssistantRepository;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.Enrollment;
import com.studypal.domain.model.course.TeachingAssistantAssignment;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.studypal.application.error.ApplicationErrorCode.RESOURCE_NOT_FOUND;

/** Course and relationship reads within the caller's account and course lock scope. */
public final class CourseRecords {
    private final CourseRepository courses;
    private final EnrollmentRepository enrollments;
    private final TeachingAssistantRepository assistants;

    public CourseRecords(CourseRepository courses, EnrollmentRepository enrollments,
                         TeachingAssistantRepository assistants) {
        this.courses = courses;
        this.enrollments = enrollments;
        this.assistants = assistants;
    }

    public Course lock(CourseId id, LockMode mode) {
        return courses.lockById(id, mode).orElseThrow(CourseRecords::missing);
    }

    public Optional<Enrollment> enrollment(CourseId courseId, UserId studentId) {
        return enrollments.findByCourseIdAndStudentId(courseId, studentId);
    }

    public Optional<TeachingAssistantAssignment> appointment(CourseId courseId, UserId assistantId) {
        return assistants.findByCourseIdAndAssistantId(courseId, assistantId);
    }

    /** Candidate visibility only. Recheck each relationship under its Course lock. */
    public Set<CourseId> studentCourseCandidates(UserId studentId) {
        return Stream.concat(enrollments.findByStudentId(studentId).stream().map(Enrollment::courseId),
                assistants.findByAssistantId(studentId).stream().map(TeachingAssistantAssignment::courseId))
                .collect(Collectors.toSet());
    }

    public static ApplicationException missing() {
        return new ApplicationException(RESOURCE_NOT_FOUND, "The course does not exist or is inaccessible.");
    }
}

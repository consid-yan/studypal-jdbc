package com.studypal.application.course.query;

import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.domain.model.user.account.Role;

import java.util.List;
import java.util.Optional;

import static com.studypal.application.course.query.CourseWorkspace.*;

/** Course listings and statistics. Application authorizes access to the requested scope. */
public interface CourseQueries {
    /** Returns published-assignment progress for the student's active enrollments, including archived course history. */
    List<CourseProgress> findStudentCourseProgress(UserId studentId);

    /** Current dashboard progress, including active enrollments with no published assignments. */
    List<CourseProgress> findCurrentStudentCourseProgress(UserId studentId);

    List<CourseSummary> findAll();

    List<CourseSummary> findByCode(CourseCode code);

    List<CourseSummary> findByLecturerId(UserId lecturerId);

    /** Aggregates courses for the responsible lecturer, counting active enrollments and published assignments. */
    LecturerCourseStatistics findLecturerStatistics(UserId lecturerId);

    /** Current teaching responsibility, active enrollment pairs and published assignment progress in one read. */
    LecturerDashboard findLecturerDashboard(UserId lecturerId);

    List<Entry> findWorkspace(UserId viewer, Role role, String search, CourseStatus status,
                              Participation participation, CourseId after, int limit);

    Optional<Entry> findWorkspaceCourse(CourseId course, UserId viewer, Role role);

    StudentTotals findStudentTotals(UserId student);

    List<Member> findRoster(CourseId course, RosterGroup group, EnrollmentStatus status,
                            boolean includeAccountStatus, UserId after, int limit);

    List<Candidate> findAssistantCandidates(CourseId course, String search, UserId after, int limit);
}

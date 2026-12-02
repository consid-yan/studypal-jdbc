package com.studypal.application.analytics;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.AccountLocks;
import com.studypal.application.access.Actor;
import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.account.query.AdministrativeDashboardQueries;
import com.studypal.application.account.query.AdministrativeDashboardStatistics;
import com.studypal.application.assignment.AssignmentRecords;
import com.studypal.application.assignment.query.LecturerAssignmentProgressQueries;
import com.studypal.application.assignment.query.LecturerAssignmentProgressSummary;
import com.studypal.application.assignment.query.StudentAssignmentQueries;
import com.studypal.application.assignment.query.StudentAssignmentSummary;
import com.studypal.application.course.query.CourseProgress;
import com.studypal.application.course.query.CourseQueries;
import com.studypal.application.course.query.CourseWorkspace.StudentTotals;
import com.studypal.application.course.query.LecturerCourseStatistics;
import com.studypal.application.course.query.LecturerDashboard;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.TransactionManager;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.assignment.AssignmentProgress;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.user.account.Role;

import java.time.Instant;
import java.time.Clock;
import java.util.List;

import static com.studypal.application.error.ApplicationErrorCode.RESOURCE_NOT_FOUND;
import static com.studypal.application.transaction.LockMode.SHARED;
import static com.studypal.application.validation.StorageLimits.micros;

public final class AnalyticsService {
    private final TransactionManager transactions;
    private final AssignmentRecords records;
    private final AccountLocks accounts;
    private final AccessPolicy policy;
    private final CourseQueries courses;
    private final StudentAssignmentQueries studentAssignments;
    private final LecturerAssignmentProgressQueries assignmentProgress;
    private final AdministrativeDashboardQueries dashboard;
    private final Clock clock;

    public AnalyticsService(TransactionManager transactions, UserAccountRepository accounts, AssignmentRecords records,
                            AccessPolicy policy, CourseQueries courses, StudentAssignmentQueries studentAssignments,
                            LecturerAssignmentProgressQueries assignmentProgress, AdministrativeDashboardQueries dashboard,
                            Clock clock) {
        this.transactions = transactions;
        this.records = records;
        this.accounts = new AccountLocks(accounts, policy);
        this.policy = policy;
        this.courses = courses;
        this.studentAssignments = studentAssignments;
        this.assignmentProgress = assignmentProgress;
        this.dashboard = dashboard;
        this.clock = clock;
    }

    public List<CourseProgress> studentCourseProgress(Actor actor) {
        return transactions.inTransaction(() -> {
            var account = accounts.actor(actor);
            policy.requireRole(account, Role.STUDENT);
            return List.copyOf(courses.findStudentCourseProgress(account.getId()));
        });
    }

    public StudentTotals studentCourseTotals(Actor actor) {
        return transactions.inTransaction(() -> {
            var account = accounts.actor(actor);
            policy.requireRole(account, Role.STUDENT);
            return courses.findStudentTotals(account.getId());
        });
    }

    public List<StudentAssignmentSummary> studentAssignments(Actor actor) {
        return transactions.inTransaction(() -> {
            var account = accounts.actor(actor);
            policy.requireRole(account, Role.STUDENT);
            return List.copyOf(studentAssignments.findByStudentId(account.getId()));
        });
    }

    public record StudentAssignment(StudentAssignmentQueries.LearningRecord record, boolean overdue) { }

    public record StudentDashboard(List<CourseProgress> courses, List<StudentAssignment> assignments) { }

    public StudentDashboard studentDashboard(Actor actor) {
        return transactions.inTransaction(() -> {
            var account = accounts.actor(actor);
            policy.requireRole(account, Role.STUDENT);
            var records = studentAssignments.findLearningRecords(account.getId());
            Instant now = micros(clock.instant());
            return new StudentDashboard(List.copyOf(courses.findCurrentStudentCourseProgress(account.getId())),
                    records.stream().filter(StudentAssignmentQueries.LearningRecord::current)
                            .map(record -> studentAssignment(record, now)).toList());
        });
    }

    public List<StudentAssignment> studentLearningRecords(Actor actor) {
        return transactions.inTransaction(() -> {
            var account = accounts.actor(actor);
            policy.requireRole(account, Role.STUDENT);
            Instant now = micros(clock.instant());
            return studentAssignments.findLearningRecords(account.getId()).stream()
                    .map(record -> studentAssignment(record, now)).toList();
        });
    }

    private static StudentAssignment studentAssignment(StudentAssignmentQueries.LearningRecord record, Instant now) {
        var assignment = record.assignment();
        return new StudentAssignment(record,
                AssignmentProgress.isOverdue(assignment.deadline(), assignment.completedAt().orElse(null), now));
    }

    public LecturerAssignmentProgressSummary assignmentProgress(Actor actor, AssignmentId id) {
        return transactions.inTransaction(() -> {
            var access = records.lockAssignment(actor, id, SHARED, SHARED);
            records.requireCourseStaff(access);
            policy.requirePublished(access.assignment());
            return currentProgress(id);
        });
    }

    public record TeachingReport(String courseName, String title, Instant deadline,
                                 LecturerAssignmentProgressSummary current,
                                 List<LecturerAssignmentProgressSummary.StudentProgress> history,
                                 boolean feedbackVisible) {
        public TeachingReport {
            history = List.copyOf(history);
        }
    }

    public TeachingReport teachingReport(Actor actor, AssignmentId id) {
        return transactions.inTransaction(() -> {
            var access = records.lockAssignment(actor, id, SHARED, SHARED);
            records.requireCourseStaff(access);
            return teachingReport(access, id);
        });
    }

    private TeachingReport teachingReport(AssignmentRecords.AssignmentAccess access, AssignmentId id) {
        var assignment = access.assignment();
        var course = access.course();
        boolean lecturer = policy.isResponsibleLecturer(access.actor(), course);
        if (assignment.getStatus() != AssignmentStatus.CANCELLED || !lecturer) {
            policy.requirePublished(assignment);
        }
        boolean published = assignment.getStatus() == AssignmentStatus.PUBLISHED;
        return new TeachingReport(course.getName(), assignment.getTitle(), assignment.getDeadline(),
                published ? currentProgress(id) : null, lecturer ? assignmentProgress.findHistory(id) : List.of(),
                lecturer || course.getStatus() == CourseStatus.ACTIVE);
    }

    private LecturerAssignmentProgressSummary currentProgress(AssignmentId id) {
        return assignmentProgress.findByAssignmentId(id).orElseThrow(() ->
                new ApplicationException(RESOURCE_NOT_FOUND, "The assignment statistics are unavailable."));
    }

    public LecturerCourseStatistics lecturerCourses(Actor actor) {
        return transactions.inTransaction(() -> {
            var account = accounts.actor(actor);
            policy.requireRole(account, Role.LECTURER);
            return courses.findLecturerStatistics(account.getId());
        });
    }

    public LecturerDashboard lecturerDashboard(Actor actor) {
        return transactions.inTransaction(() -> {
            var account = accounts.actor(actor);
            policy.requireRole(account, Role.LECTURER);
            return courses.findLecturerDashboard(account.getId());
        });
    }

    public AdministrativeDashboardStatistics administration(Actor actor) {
        return transactions.inTransaction(() -> {
            policy.requireRole(accounts.actor(actor), Role.ADMIN);
            return dashboard.getStatistics();
        });
    }
}

package com.studypal.application.course;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.AccountLocks;
import com.studypal.application.access.Actor;
import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.assignment.AssignmentProgressInitializer;
import com.studypal.application.course.port.CourseRepository;
import com.studypal.application.course.port.EnrollmentRepository;
import com.studypal.application.course.port.TeachingAssistantRepository;
import com.studypal.application.course.query.CourseQueries;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.TransactionManager;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.Enrollment;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.domain.model.course.InvitationCode;
import com.studypal.domain.model.course.TeachingAssistantAssignment;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.UserAccount;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static com.studypal.application.error.ApplicationErrorCode.*;
import static com.studypal.application.course.query.CourseWorkspace.*;
import static com.studypal.application.transaction.LockMode.*;
import static com.studypal.application.validation.StorageLimits.micros;
import static com.studypal.application.validation.StorageLimits.varchar;

public final class CourseMembershipService {
    private final TransactionManager transactions;
    private final CourseRepository courses;
    private final EnrollmentRepository enrollments;
    private final TeachingAssistantRepository assistants;
    private final AssignmentProgressInitializer initializer;
    private final AccountLocks accounts;
    private final CourseRecords records;
    private final AccessPolicy policy;
    private final CourseQueries queries;
    private final Clock clock;

    public CourseMembershipService(TransactionManager transactions, UserAccountRepository accounts,
                                   CourseRepository courses, EnrollmentRepository enrollments,
                                   TeachingAssistantRepository assistants, AssignmentProgressInitializer initializer,
                                   CourseRecords records, AccessPolicy policy, Clock clock, CourseQueries queries) {
        this.transactions = transactions;
        this.courses = courses;
        this.enrollments = enrollments;
        this.assistants = assistants;
        this.initializer = initializer;
        this.records = records;
        this.accounts = new AccountLocks(accounts, policy);
        this.policy = policy;
        this.clock = clock;
        this.queries = queries;
    }

    public Enrollment joinCourse(Actor actor, InvitationCode code) {
        return transactions.inTransaction(() -> {
            UserAccount student = accounts.actor(actor);
            policy.requireRole(student, Role.STUDENT);
            CourseId courseId = courses.findByInvitationCode(code).orElseThrow(CourseMembershipService::invalidCode);
            Course course = records.lock(courseId, EXCLUSIVE);
            Instant now = micros(clock.instant());
            policy.requireActiveCourse(course);
            if (course.getInvitationCode().filter(code::equals).isEmpty() || !course.hasValidInvitation(now)) {
                throw invalidCode();
            }

            Optional<Enrollment> previous = records.enrollment(courseId, student.getId());
            if (previous.filter(e -> e.status() == EnrollmentStatus.ACTIVE).isPresent()) {
                throw new ApplicationException(ALREADY_ENROLLED, "The student is already enrolled.");
            }
            if (previous.filter(e -> e.status() == EnrollmentStatus.REMOVED).isPresent()) {
                throw new ApplicationException(CONFLICT, "A removed enrollment requires reinstatement.");
            }
            requireNoAppointment(courseId, student.getId());
            Enrollment enrollment;
            if (previous.isPresent()) {
                enrollment = previous.get();
                enrollment.rejoin();
                enrollments.update(enrollment);
            } else {
                enrollment = enrollments.insert(courseId, student.getId(), now);
            }
            initializer.initializeForEnrollment(courseId, student.getId());
            return enrollment;
        });
    }

    public Enrollment withdrawFromCourse(Actor actor, CourseId courseId) {
        return transactions.inTransaction(() -> {
            UserAccount student = accounts.actor(actor);
            policy.requireRole(student, Role.STUDENT);
            Course course = records.lock(courseId, EXCLUSIVE);
            policy.requireActiveCourse(course);
            Optional<Enrollment> current = records.enrollment(courseId, student.getId());
            policy.requireActiveEnrollment(current);
            Enrollment enrollment = current.orElseThrow();
            enrollment.withdraw(micros(clock.instant()));
            enrollments.update(enrollment);
            return enrollment;
        });
    }

    public Enrollment removeStudent(Actor actor, CourseId courseId, UserId studentId) {
        return withTarget(actor, courseId, studentId, false, membership -> {
            policy.requireCourseAdministrator(membership.actor(), membership.course());
            policy.requireActiveCourse(membership.course());
            Optional<Enrollment> current = records.enrollment(courseId, studentId);
            policy.requireActiveEnrollment(current);
            Enrollment enrollment = current.orElseThrow();
            enrollment.remove(micros(clock.instant()));
            enrollments.update(enrollment);
            return enrollment;
        });
    }

    public Enrollment reinstateStudent(Actor actor, CourseId courseId, UserId studentId) {
        return withTarget(actor, courseId, studentId, false, membership -> {
            policy.requireCourseAdministrator(membership.actor(), membership.course());
            policy.requireActiveCourse(membership.course());
            requireNoAppointment(courseId, studentId);
            Enrollment enrollment = records.enrollment(courseId, studentId).orElseThrow(() ->
                    new ApplicationException(NOT_ENROLLED, "The student has no enrollment to reinstate."));
            enrollment.reinstate();
            enrollments.update(enrollment);
            initializer.initializeForEnrollment(courseId, studentId);
            return enrollment;
        });
    }

    public TeachingAssistantAssignment appointTeachingAssistant(Actor actor, CourseId courseId, UserId studentId) {
        return withTarget(actor, courseId, studentId, true, membership -> {
            policy.requireResponsibleLecturer(membership.actor(), membership.course());
            policy.requireActiveCourse(membership.course());
            if (enrollments.existsActiveByCourseIdAndStudentId(courseId, studentId)) {
                throw new ApplicationException(CONFLICT, "An active learner cannot be appointed as an assistant.");
            }
            requireNoAppointment(courseId, studentId);
            TeachingAssistantAssignment appointment = new TeachingAssistantAssignment(
                    courseId, studentId, micros(clock.instant()));
            assistants.insert(appointment);
            return appointment;
        });
    }

    public void revokeTeachingAssistant(Actor actor, CourseId courseId, UserId studentId) {
        withTarget(actor, courseId, studentId, false, membership -> {
            policy.requireResponsibleLecturer(membership.actor(), membership.course());
            policy.requireActiveCourse(membership.course());
            if (!assistants.deleteById(courseId, studentId)) {
                throw new ApplicationException(RESOURCE_NOT_FOUND, "The teaching assistant appointment does not exist.");
            }
            return null;
        });
    }

    public Optional<Enrollment> ownEnrollment(Actor actor, CourseId courseId) {
        return transactions.inTransaction(() -> {
            UserAccount account = accounts.actor(actor);
            policy.requireRole(account, Role.STUDENT);
            return records.enrollment(courseId, account.getId());
        });
    }

    public List<Enrollment> activeEnrollments(Actor actor, CourseId courseId) {
        return transactions.inTransaction(() -> {
            UserAccount account = accounts.actor(actor);
            Course course = records.lock(courseId, SHARED);
            if (account.getRole() != Role.ADMIN) {
                policy.requireCourseStaff(account, course, records.appointment(courseId, account.getId()));
            }
            return List.copyOf(enrollments.findActiveByCourseId(courseId));
        });
    }

    public List<TeachingAssistantAssignment> teachingAssistants(Actor actor, CourseId courseId) {
        return transactions.inTransaction(() -> {
            UserAccount account = accounts.actor(actor);
            Course course = records.lock(courseId, SHARED);
            policy.requireCourseAdministrator(account, course);
            return List.copyOf(assistants.findByCourseId(courseId));
        });
    }

    public record Roster(Page<Member> page, boolean canManage, boolean canViewHistory) { }

    public Roster roster(Actor actor, CourseId courseId, RosterGroup group, EnrollmentStatus status, UserId after) {
        return transactions.inTransaction(() -> {
            UserAccount viewer = accounts.actor(actor);
            Course course = records.lock(courseId, SHARED);
            boolean history = viewer.getRole() == Role.ADMIN || policy.isResponsibleLecturer(viewer, course);
            if (!history) {
                policy.requireCourseStaff(viewer, course, records.appointment(courseId, viewer.getId()));
                if (group != RosterGroup.ENROLLMENTS || status != null && status != EnrollmentStatus.ACTIVE) {
                    throw new ApplicationException(ACCESS_DENIED, "Only the active roster is available.");
                }
            }
            boolean canManage = history && course.getStatus() == CourseStatus.ACTIVE;
            EnrollmentStatus scope = history ? status : EnrollmentStatus.ACTIVE;
            return new Roster(Page.from(queries.findRoster(courseId, group, scope, history, after, PAGE_SIZE + 1),
                    member -> member.id().value()), canManage, history);
        });
    }

    public Page<Candidate> assistantCandidates(Actor actor, CourseId id, String search, UserId after) {
        return transactions.inTransaction(() -> {
            UserAccount viewer = accounts.actor(actor);
            Course course = records.lock(id, SHARED);
            policy.requireResponsibleLecturer(viewer, course);
            policy.requireActiveCourse(course);
            String keyword = search == null ? null : varchar(search.strip(), 100, "Student search");
            return Page.from(queries.findAssistantCandidates(id, keyword, after, PAGE_SIZE + 1),
                    candidate -> candidate.id().value());
        });
    }

    private <T> T withTarget(Actor actor, CourseId courseId, UserId studentId, boolean activeTarget,
                             Function<Membership, T> action) {
        return transactions.inTransaction(() -> {
            Map<UserId, UserAccount> locked = accounts.lock(actor, Map.of(studentId, SHARED));
            UserAccount student = locked.get(studentId);
            policy.requireRole(student, Role.STUDENT);
            if (activeTarget) {
                policy.requireActive(student);
            }
            Course course = records.lock(courseId, EXCLUSIVE);
            return action.apply(new Membership(locked.get(actor.userId()), course));
        });
    }

    private record Membership(UserAccount actor, Course course) { }

    private void requireNoAppointment(CourseId courseId, UserId studentId) {
        if (assistants.existsByCourseIdAndAssistantId(courseId, studentId)) {
            throw new ApplicationException(CONFLICT, "The student already holds a teaching assistant appointment.");
        }
    }

    private static ApplicationException invalidCode() {
        return new ApplicationException(RESOURCE_NOT_FOUND, "The invitation is invalid or expired.");
    }
}

package com.studypal.application.assignment;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.AccountLocks;
import com.studypal.application.access.Actor;
import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.assignment.port.AssignmentProgressRepository;
import com.studypal.application.assignment.port.AssignmentRepository;
import com.studypal.application.course.CourseRecords;
import com.studypal.application.course.port.EnrollmentRepository;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.BusinessRetry;
import com.studypal.application.transaction.LockMode;
import com.studypal.application.transaction.TransactionManager;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.Assignment;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.Enrollment;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.UserAccount;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static com.studypal.application.error.ApplicationErrorCode.*;
import static com.studypal.application.transaction.LockMode.*;
import static com.studypal.application.validation.StorageLimits.*;
import static com.studypal.domain.error.DomainErrorCode.INVALID_STATE_TRANSITION;

public final class AssignmentService {
    private final TransactionManager transactions;
    private final AssignmentRepository assignments;
    private final AssignmentProgressRepository progress;
    private final EnrollmentRepository enrollments;
    private final AssignmentProgressInitializer initializer;
    private final AssignmentRecords records;
    private final CourseRecords courses;
    private final AccountLocks accounts;
    private final AccessPolicy policy;
    private final Clock clock;

    public AssignmentService(TransactionManager transactions, UserAccountRepository accounts,
                             AssignmentRepository assignments, AssignmentProgressRepository progress,
                             EnrollmentRepository enrollments, AssignmentProgressInitializer initializer,
                             AssignmentRecords records, CourseRecords courses, AccessPolicy policy, Clock clock) {
        this.transactions = transactions;
        this.assignments = assignments;
        this.progress = progress;
        this.enrollments = enrollments;
        this.initializer = initializer;
        this.records = records;
        this.courses = courses;
        this.accounts = new AccountLocks(accounts, policy);
        this.policy = policy;
        this.clock = clock;
    }

    public record Requirements(String title, String description, Instant deadline, ImportanceLevel importance) { }

    public Assignment createDraft(Actor actor, CourseId courseId, Requirements requirements) {
        return transactions.inTransaction(() -> {
            UserAccount account = accounts.actor(actor);
            Course course = courses.lock(courseId, SHARED);
            policy.requireCourseStaff(account, course, courses.appointment(courseId, account.getId()));
            policy.requireActiveCourse(course);
            return assignments.insert(courseId, account.getId(), nonblank(title(requirements), "Assignment title"),
                    description(requirements),
                    micros(requirements.deadline()), requirements.importance(), micros(clock.instant()));
        });
    }

    public Assignment get(Actor actor, AssignmentId id) {
        return transactions.inTransaction(() -> {
            var access = records.lockAssignment(actor, id, SHARED, SHARED);
            if (!canView(access.actor(), access.course(), access.assignment())) {
                throw missing();
            }
            return access.assignment();
        });
    }

    public List<Assignment> list(Actor actor, CourseId courseId) {
        return transactions.inTransaction(() -> {
            UserAccount account = accounts.actor(actor);
            Course course = courses.lock(courseId, SHARED);
            if (!policy.canViewCourse(account, course, courses.enrollment(courseId, account.getId()),
                    courses.appointment(courseId, account.getId()))) {
                throw missing();
            }
            return assignments.findByCourseId(courseId).stream()
                    .filter(assignment -> canView(account, course, assignment)).toList();
        });
    }

    public String teachingCreatorName(Actor actor, AssignmentId id) {
        return transactions.inTransaction(() -> {
            var access = records.lockAssignment(actor, id, SHARED, SHARED);
            records.requireCourseStaff(access);
            if (!canView(access.actor(), access.course(), access.assignment())) {
                throw missing();
            }
            return records.displayName(access.assignment().getCreatorId());
        });
    }

    private boolean canView(UserAccount account, Course course, Assignment assignment) {
        return policy.canViewAssignment(account, course, assignment,
                courses.enrollment(course.getId(), account.getId()),
                progress.findByAssignmentIdAndStudentId(assignment.getId(), account.getId()),
                courses.appointment(course.getId(), account.getId()));
    }

    public Assignment updateDraft(Actor actor, AssignmentId id, Requirements requirements) {
        return transactions.inTransaction(() -> {
            Assignment draft = lockDraft(actor, id);
            revise(draft, requirements);
            assignments.update(draft);
            return draft;
        });
    }

    public void deleteDraft(Actor actor, AssignmentId id) {
        transactions.inTransaction(() -> {
            lockDraft(actor, id);
            if (!assignments.deleteDraft(id)) {
                throw missing();
            }
        });
    }

    private Assignment lockDraft(Actor actor, AssignmentId id) {
        var access = records.lockAssignment(actor, id, SHARED, EXCLUSIVE);
        policy.requireDraftAuthorOrLecturer(access.actor(), access.course(), access.assignment(),
                courses.appointment(access.course().getId(), access.actor().getId()));
        policy.requireActiveCourse(access.course());
        if (access.assignment().getStatus() != AssignmentStatus.DRAFT) {
            throw new DomainException(INVALID_STATE_TRANSITION, "Only draft assignments can be edited or deleted here.");
        }
        return access.assignment();
    }

    public Assignment publish(Actor actor, AssignmentId id) {
        return BusinessRetry.afterDiscovery(transactions, () -> {
            UserAccount actorSnapshot = accounts.activeSnapshot(actor);
            policy.requireRole(actorSnapshot, Role.LECTURER);
            UserId actorId = actorSnapshot.getId();
            CourseId courseId = assignments.findById(id).orElseThrow(AssignmentService::missing).getCourseId();
            Map<UserId, LockMode> plan = new HashMap<>();
            roster(courseId).forEach(studentId -> plan.put(studentId, SHARED));
            return transactions.inTransaction(() -> {
                Map<UserId, UserAccount> locked = accounts.lock(actor, plan);
                Course course = courses.lock(courseId, EXCLUSIVE);
                policy.requireResponsibleLecturer(locked.get(actorId), course);
                policy.requireActiveCourse(course);
                List<UserId> currentRoster = roster(courseId);
                if (!locked.keySet().containsAll(currentRoster)) {
                    BusinessRetry.discoveryChanged();
                }
                Assignment assignment = assignments.lockById(id, EXCLUSIVE).orElseThrow(AssignmentService::missing);
                if (!assignment.getCourseId().equals(courseId)) {
                    BusinessRetry.discoveryChanged();
                }
                assignment.publish();
                assignments.update(assignment);
                initializer.initializeForPublishedAssignment(id, currentRoster);
                return assignment;
            });
        });
    }

    private List<UserId> roster(CourseId courseId) {
        return enrollments.findActiveByCourseId(courseId).stream().map(Enrollment::studentId).toList();
    }

    public Assignment revisePublished(Actor actor, AssignmentId id, Requirements requirements) {
        return changeAsLecturer(actor, id, assignment -> {
            if (assignment.getStatus() != AssignmentStatus.PUBLISHED) {
                throw new DomainException(INVALID_STATE_TRANSITION, "Only published assignments can be revised here.");
            }
            revise(assignment, requirements);
        });
    }

    public Assignment cancel(Actor actor, AssignmentId id) {
        return changeAsLecturer(actor, id, Assignment::cancel);
    }

    private Assignment changeAsLecturer(Actor actor, AssignmentId id, Consumer<Assignment> change) {
        return transactions.inTransaction(() -> {
            var access = records.lockAssignment(actor, id, SHARED, EXCLUSIVE);
            policy.requireResponsibleLecturer(access.actor(), access.course());
            policy.requireActiveCourse(access.course());
            change.accept(access.assignment());
            assignments.update(access.assignment());
            return access.assignment();
        });
    }

    private static void revise(Assignment assignment, Requirements requirements) {
        assignment.reviseRequirements(title(requirements), description(requirements), micros(requirements.deadline()),
                requirements.importance());
    }

    private static String title(Requirements requirements) {
        return varchar(requirements.title(), 200, "Assignment title");
    }

    private static String description(Requirements requirements) {
        return text(requirements.description(), "Description");
    }

    private static ApplicationException missing() {
        return new ApplicationException(RESOURCE_NOT_FOUND, "The assignment does not exist or is inaccessible.");
    }
}

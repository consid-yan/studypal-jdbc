package com.studypal.application.assignment;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.AccountLocks;
import com.studypal.application.access.Actor;
import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.assignment.port.AssignmentProgressRepository;
import com.studypal.application.assignment.port.AssignmentRepository;
import com.studypal.application.course.CourseRecords;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.transaction.LockMode;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.Assignment;
import com.studypal.domain.model.assignment.AssignmentProgress;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.Enrollment;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.UserAccount;

import java.util.Optional;

import static com.studypal.application.error.ApplicationErrorCode.*;
import static com.studypal.application.transaction.LockMode.SHARED;

/** Resolves immutable parent references and acquires ordered locks inside the caller's transaction. */
public final class AssignmentRecords {
    private final AccountLocks accounts;
    private final UserAccountRepository userAccounts;
    private final CourseRecords courses;
    private final AssignmentRepository assignments;
    private final AssignmentProgressRepository progress;
    private final AccessPolicy policy;

    public AssignmentRecords(UserAccountRepository accounts, CourseRecords courses, AssignmentRepository assignments,
                             AssignmentProgressRepository progress, AccessPolicy policy) {
        this.accounts = new AccountLocks(accounts, policy);
        this.userAccounts = accounts;
        this.courses = courses;
        this.assignments = assignments;
        this.progress = progress;
        this.policy = policy;
    }

    public record AssignmentAccess(UserAccount actor, Course course, Assignment assignment) { }

    public record ProgressAccess(UserAccount actor, Course course, Assignment assignment,
                                 AssignmentProgress progress) { }

    public AssignmentAccess lockAssignment(Actor actor, AssignmentId assignmentId,
                                           LockMode courseMode, LockMode assignmentMode) {
        return lockAssignment(accounts.actor(actor), assignmentId, courseMode, assignmentMode);
    }

    public AssignmentAccess lockAssignment(UserAccount lockedActor, AssignmentId assignmentId,
                                           LockMode courseMode, LockMode assignmentMode) {
        Assignment candidate = assignments.findById(assignmentId).orElseThrow(AssignmentRecords::missingAssignment);
        Course course = courses.lock(candidate.getCourseId(), courseMode);
        Assignment assignment = assignments.lockById(assignmentId, assignmentMode)
                .orElseThrow(AssignmentRecords::missingAssignment);
        if (!assignment.getCourseId().equals(course.getId())) {
            throw new ApplicationException(CONFLICT, "The assignment relationship changed.");
        }
        return new AssignmentAccess(lockedActor, course, assignment);
    }

    public ProgressAccess lockProgress(Actor actor, AssignmentProgressId id, LockMode mode) {
        return lockProgress(lockActor(actor), id, mode);
    }

    UserAccount lockActor(Actor actor) {
        return accounts.actor(actor);
    }

    ProgressAccess lockProgress(UserAccount account, AssignmentProgressId id, LockMode mode) {
        AssignmentProgress candidate = progress.findById(id).orElseThrow(AssignmentRecords::missingProgress);
        AssignmentAccess scope = lockAssignment(account, candidate.getAssignmentId(), SHARED, SHARED);
        return lockProgress(scope, id, mode);
    }

    public ProgressAccess lockOwnProgress(Actor actor, AssignmentId assignmentId) {
        UserAccount account = accounts.actor(actor);
        policy.requireRole(account, Role.STUDENT);
        AssignmentAccess scope = lockAssignment(account, assignmentId, SHARED, SHARED);
        AssignmentProgress candidate = progress.findByAssignmentIdAndStudentId(assignmentId, scope.actor().getId())
                .orElseThrow(AssignmentRecords::missingProgress);
        ProgressAccess access = lockProgress(scope, candidate.getId(), SHARED);
        requireProgressOwner(access);
        return access;
    }

    private ProgressAccess lockProgress(AssignmentAccess scope, AssignmentProgressId id, LockMode mode) {
        AssignmentProgress current = progress.lockById(id, mode).orElseThrow(AssignmentRecords::missingProgress);
        if (!current.getAssignmentId().equals(scope.assignment().getId())) {
            throw new ApplicationException(CONFLICT, "The progress relationship changed.");
        }
        return new ProgressAccess(scope.actor(), scope.course(), scope.assignment(), current);
    }

    public void requireProgressOwner(ProgressAccess access) {
        policy.requireProgressOwner(access.actor(), access.progress());
    }

    ProgressAccess personalRecord(Actor actor, AssignmentId id) {
        var access = lockOwnProgress(actor, id);
        if (access.assignment().getStatus() == AssignmentStatus.DRAFT) {
            throw missingAssignment();
        }
        return access;
    }

    public void requireCourseStaff(AssignmentAccess access) {
        requireCourseStaff(access.actor(), access.course());
    }

    public void requireCourseStaff(ProgressAccess access) {
        requireCourseStaff(access.actor(), access.course());
    }

    void requireFeedbackRead(ProgressAccess access) {
        policy.requireFeedbackRead(access.actor(), access.course(), access.assignment(), access.progress(),
                targetEnrollment(access), courses.appointment(access.course().getId(), access.actor().getId()));
    }

    void requireTeachingFeedbackRead(ProgressAccess access, Optional<Enrollment> enrollment) {
        policy.requireTeachingFeedbackRead(access.actor(), access.course(), access.assignment(), access.progress(),
                enrollment, courses.appointment(access.course().getId(), access.actor().getId()));
    }

    Optional<Enrollment> targetEnrollment(ProgressAccess access) {
        return courses.enrollment(access.course().getId(), access.progress().getStudentId());
    }

    String displayName(UserId id) {
        return userAccounts.findById(id).map(UserAccount::getFullName).orElseThrow(() ->
                new ApplicationException(PERSISTENCE_FAILURE, "A referenced account is missing."));
    }

    private void requireCourseStaff(UserAccount actor, Course course) {
        policy.requireCourseStaff(actor, course, courses.appointment(course.getId(), actor.getId()));
    }

    public void requireWritableProgress(ProgressAccess access) {
        policy.requireActiveCourse(access.course());
        policy.requirePublished(access.assignment());
        requireActiveTargetEnrollment(access);
    }

    public void requireActiveTargetEnrollment(ProgressAccess access) {
        policy.requireActiveEnrollment(targetEnrollment(access));
    }

    private static ApplicationException missingAssignment() {
        return new ApplicationException(RESOURCE_NOT_FOUND, "The assignment does not exist or is inaccessible.");
    }

    private static ApplicationException missingProgress() {
        return new ApplicationException(RESOURCE_NOT_FOUND, "The progress does not exist or is inaccessible.");
    }
}

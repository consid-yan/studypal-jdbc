package com.studypal;

import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.assignment.AssignmentProgressInitializer;
import com.studypal.application.assignment.LearningStepService;
import com.studypal.application.assignment.port.AssignmentProgressRepository;
import com.studypal.application.course.CourseMembershipService;
import com.studypal.application.course.CourseRecords;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.model.course.Enrollment;
import com.studypal.domain.model.user.account.UserAccount;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static com.studypal.ApplicationMySqlFixture.*;
import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.application.error.ApplicationErrorCode.*;
import static com.studypal.application.transaction.LockMode.SHARED;
import static com.studypal.domain.model.assignment.ProgressStatus.NOT_STARTED;
import static com.studypal.domain.model.course.EnrollmentStatus.ACTIVE;
import static com.studypal.domain.model.course.EnrollmentStatus.REMOVED;
import static com.studypal.domain.model.user.account.AccountStatus.DISABLED;

public final class DisabledReinstatementMySqlChecks {
    private final ApplicationMySqlFixture f = new ApplicationMySqlFixture();

    public static void main(String[] args) {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use a disposable schema with demo fixtures");
        var suite = new DisabledReinstatementMySqlChecks();
        suite.reinstatesAndBackfillsAtomically();
        suite.rejectsArchivedCourseAndAssistant();
        suite.serializesWithDisablement();
        System.out.println("Passed P04 disabled reinstatement, rollback, restrictions, and account-state race.");
    }

    private void reinstatesAndBackfillsAtomically() {
        var student = f.accounts.createStudent(ADMIN, username("p04-student"), details("p04-student"), PASSWORD,
                student(950001, MAJOR)).identity().actor();
        var course = f.openCourse();
        var invitation = f.invite(course);
        var original = f.membership.joinCourse(student, invitation);
        var assignment = f.publish(course);
        var progress = f.progressFor(assignment, student);
        f.progressService.updateNotes(student, progress.getId(), "Keep this progress");
        var step = f.stepService.create(student, progress.getId(), new LearningStepService.Details("Keep this step", null),
                null, null);
        var feedback = f.feedbackService.create(LECTURER, progress.getId(), "Keep this feedback");
        f.accounts.disable(ADMIN, student.userId());
        f.membership.removeStudent(LECTURER, course, student.userId());
        var firstMissing = f.publish(course);
        var secondMissing = f.publish(course);

        fails(ACCESS_DENIED, () -> f.membership.reinstateStudent(SECOND_LECTURER, course, student.userId()));
        fails(ACCESS_DENIED, () -> f.membership.reinstateStudent(STUDENT, course, student.userId()));
        fails(ACCESS_DENIED, () -> f.membership.reinstateStudent(ADMIN, course, LECTURER.userId()));
        fails(ACCOUNT_DISABLED, () -> f.membership.appointTeachingAssistant(LECTURER, course, student.userId()));

        var inserts = new AtomicInteger();
        var progressPort = after(AssignmentProgressRepository.class, f.progress, "insert", args -> true, () -> {
            if (inserts.incrementAndGet() == 2) {
                throw new ApplicationException(PERSISTENCE_FAILURE, "Synthetic backfill failure");
            }
        });
        var failing = new CourseMembershipService(f.transactions, f.users, f.courses, f.enrollments, f.assistants,
                new AssignmentProgressInitializer(f.assignments, progressPort),
                new CourseRecords(f.courses, f.enrollments, f.assistants), f.policy, CLOCK, f.courseQueries);
        fails(PERSISTENCE_FAILURE, () -> failing.reinstateStudent(LECTURER, course, student.userId()));
        check(inserts.get() == 2
                        && f.enrollments.findById(original.id()).orElseThrow().status() == REMOVED
                        && f.progress.findByAssignmentIdAndStudentId(firstMissing, student.userId()).isEmpty()
                        && f.progress.findByAssignmentIdAndStudentId(secondMissing, student.userId()).isEmpty(),
                "Failed backfill must roll back the enrollment change and every progress insert");

        checkReinstated(original, f.membership.reinstateStudent(LECTURER, course, student.userId()));
        check(f.progressFor(firstMissing, student).getStatus() == NOT_STARTED
                        && f.progressFor(secondMissing, student).getStatus() == NOT_STARTED,
                "Reinstatement must backfill all published assignments");
        check(f.progressFor(assignment, student).getId().equals(progress.getId())
                        && f.progressFor(assignment, student).getNotes().equals(Optional.of("Keep this progress"))
                        && f.steps.findById(step.getId()).isPresent() && f.feedback.findById(feedback.getId()).isPresent(),
                "Reinstatement must preserve existing progress, steps, and feedback");
        check(f.progressFor(f.publish(course), student).getStatus() == NOT_STARTED,
                "Publication must initialize progress for the reinstated disabled student");
        f.membership.removeStudent(ADMIN, course, student.userId());
        checkReinstated(original, f.membership.reinstateStudent(ADMIN, course, student.userId()));
        check(f.users.findById(student.userId()).orElseThrow().getStatus() == DISABLED,
                "An active enrollment must leave the student account disabled");
        fails(INVALID_CREDENTIALS, () -> f.auth.authenticate(username("p04-student").value(), PASSWORD));
        fails(INVALID_CREDENTIALS, () -> f.auth.authenticate(details("p04-student").email().value(), PASSWORD));
        fails(ACCOUNT_DISABLED, () -> f.auth.currentIdentity(student));
        fails(ACCOUNT_DISABLED, () -> f.membership.joinCourse(student, invitation));
        fails(ACCOUNT_DISABLED, () -> f.membership.withdrawFromCourse(student, course));
        fails(ACCOUNT_DISABLED, () -> f.progressService.complete(student, progress.getId()));
        fails(ACCOUNT_DISABLED, () -> f.stepService.complete(student, step.getId()));
    }

    private void rejectsArchivedCourseAndAssistant() {
        var course = f.openCourse();
        var student = actor(6);
        var enrollment = f.membership.joinCourse(student, f.invite(course));
        f.membership.removeStudent(LECTURER, course, student.userId());
        f.membership.appointTeachingAssistant(LECTURER, course, student.userId());
        f.accounts.disable(ADMIN, student.userId());
        fails(CONFLICT, () -> f.membership.reinstateStudent(LECTURER, course, student.userId()));
        f.membership.revokeTeachingAssistant(LECTURER, course, student.userId());
        f.courseService.archive(LECTURER, course);
        fails(COURSE_ARCHIVED, () -> f.membership.reinstateStudent(ADMIN, course, student.userId()));
        check(f.enrollments.findById(enrollment.id()).orElseThrow().status() == REMOVED,
                "Rejected requests must preserve the removed enrollment");
    }

    private void serializesWithDisablement() {
        var course = f.openCourse();
        var student = actor(7);
        var original = f.membership.joinCourse(student, f.invite(course));
        f.membership.removeStudent(LECTURER, course, student.userId());
        var published = f.publish(course);
        var gate = new Gate();
        var beforeSharedLock = new CountDownLatch(1);
        var disablePort = after(UserAccountRepository.class, f.users, "update", args ->
                ((UserAccount) args[0]).getId().equals(student.userId()), gate::pauseOnce);
        var reinstatePort = before(UserAccountRepository.class, f.users, "lockById", args ->
                args[0].equals(student.userId()) && args[1] == SHARED, beforeSharedLock::countDown);
        var disabling = f.accounts(disablePort, f.students, f.courses, f.passwords);
        var reinstating = f.membership(reinstatePort, f.courses);
        race(gate, () -> disabling.disable(ADMIN, student.userId()), beforeSharedLock,
                () -> checkReinstated(original, reinstating.reinstateStudent(LECTURER, course, student.userId())));
        check(f.users.findById(student.userId()).orElseThrow().getStatus() == DISABLED
                        && f.progressFor(published, student).getStatus() == NOT_STARTED,
                "Concurrent disablement and reinstatement must commit both independent state changes");
    }

    private static void checkReinstated(Enrollment original, Enrollment restored) {
        check(restored.id().equals(original.id()) && restored.enrolledAt().equals(original.enrolledAt())
                        && restored.status() == ACTIVE && restored.deactivatedAt().isEmpty(),
                "Reinstatement must reactivate the original enrollment and clear deactivation");
    }
}

package com.studypal;

import com.studypal.application.access.AccessPolicy;
import com.studypal.application.access.Actor;
import com.studypal.application.account.AccountService;
import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.id.AssignmentFeedbackId;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.EnrollmentId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.Assignment;
import com.studypal.domain.model.assignment.AssignmentFeedback;
import com.studypal.domain.model.assignment.AssignmentProgress;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.course.AcademicYear;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.Enrollment;
import com.studypal.domain.model.course.Semester;
import com.studypal.domain.model.course.TeachingAssistantAssignment;
import com.studypal.domain.model.course.Term;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.PasswordHash;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.UserAccount;
import com.studypal.domain.model.user.account.Username;

import java.time.Instant;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.JdbcTransactionChecks.expect;
import static com.studypal.application.error.ApplicationErrorCode.*;

public final class ApplicationAccessPolicyChecks {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    public static void main(String[] args) {
        var policy = new AccessPolicy();
        var lecturer = account(1, Role.LECTURER);
        var replacement = account(2, Role.LECTURER);
        var assistant = account(3, Role.STUDENT);
        var student = account(4, Role.STUDENT);
        var admin = account(5, Role.ADMIN);
        var course = new Course(new CourseId(1), new CourseCode("APP202"), lecturer.getId(),
                "Application policy", new Semester(new AcademicYear(2026), Term.AUTUMN), null, NOW);
        var assignment = new Assignment(new AssignmentId(1), course.getId(), assistant.getId(), "Draft",
                null, NOW, ImportanceLevel.MEDIUM, NOW);
        var otherDraft = new Assignment(new AssignmentId(2), course.getId(), lecturer.getId(), "Another draft",
                null, NOW, ImportanceLevel.MEDIUM, NOW);
        var enrollment = new Enrollment(new EnrollmentId(1), course.getId(), student.getId(), NOW);
        var progress = new AssignmentProgress(new AssignmentProgressId(1), assignment.getId(), student.getId());
        var appointment = Optional.of(new TeachingAssistantAssignment(course.getId(), assistant.getId(), NOW));
        var targetEnrollment = Optional.of(enrollment);

        policy.requireDraftAuthorOrLecturer(assistant, course, assignment, appointment);
        policy.requireDraftAuthorOrLecturer(lecturer, course, assignment, Optional.empty());
        denied(ACCESS_DENIED, () -> policy.requireDraftAuthorOrLecturer(assistant, course, otherDraft, appointment));
        denied(ACCESS_DENIED, () -> policy.requireDraftAuthorOrLecturer(assistant, course, assignment, Optional.empty()));
        denied(ACCESS_DENIED, () -> policy.requireCourseStaff(student, course, appointment));
        denied(ACCESS_DENIED, () -> policy.requireCourseStaff(assistant, course, Optional.of(
                new TeachingAssistantAssignment(new CourseId(2), assistant.getId(), NOW))));
        check(!policy.canViewAssignment(student, course, assignment, Optional.of(enrollment), Optional.empty(),
                Optional.empty()), "An active learner cannot read drafts");

        assignment.publish();
        policy.requireFeedbackRead(student, course, assignment, progress, targetEnrollment, Optional.empty());
        policy.requireFeedbackRead(lecturer, course, assignment, progress, targetEnrollment, Optional.empty());
        policy.requireFeedbackRead(assistant, course, assignment, progress, targetEnrollment, appointment);
        denied(ACCESS_DENIED, () -> policy.requireFeedbackRead(admin, course, assignment, progress,
                targetEnrollment, Optional.empty()));
        denied(ACCESS_DENIED, () -> policy.requireFeedbackRead(assistant, course, assignment, progress,
                targetEnrollment, Optional.empty()));
        var unrelatedEnrollment = Optional.of(new Enrollment(new EnrollmentId(2), course.getId(), admin.getId(), NOW));
        denied(ACCESS_DENIED, () -> policy.requireFeedbackRead(assistant, course, assignment, progress,
                unrelatedEnrollment, appointment));
        check(policy.canViewAssignment(student, course, assignment, Optional.of(enrollment), Optional.empty(),
                Optional.empty()), "An active learner may read published work with missing progress");
        var feedback = new AssignmentFeedback(new AssignmentFeedbackId(1), progress.getId(), lecturer.getId(), "Feedback", NOW);
        policy.requireFeedbackAuthor(lecturer, feedback);
        course.reassignLecturer(replacement.getId());
        denied(ACCESS_DENIED, () -> policy.requireFeedbackRead(lecturer, course, assignment, progress,
                targetEnrollment, Optional.empty()));
        policy.requireFeedbackRead(replacement, course, assignment, progress, targetEnrollment, Optional.empty());
        denied(ACCESS_DENIED, () -> policy.requireResponsibleLecturer(lecturer, course));
        denied(ACCESS_DENIED, () -> policy.requireFeedbackAuthor(replacement, feedback));

        enrollment.withdraw(NOW);
        denied(ACCESS_DENIED, () -> policy.requireFeedbackRead(assistant, course, assignment, progress,
                targetEnrollment, appointment));
        policy.requirePrivateStepOwner(student, progress);
        denied(ACCESS_DENIED, () -> policy.requirePrivateStepOwner(admin, progress));
        denied(NOT_ENROLLED, () -> policy.requireActiveEnrollment(Optional.of(enrollment)));
        check(!policy.canViewAssignment(student, course, assignment, Optional.of(enrollment), Optional.empty(),
                Optional.empty()), "Historical enrollment alone gives no access to work without own progress");
        assignment.cancel();
        course.archive(NOW);
        policy.requireFeedbackRead(student, course, assignment, progress, targetEnrollment, Optional.empty());
        policy.requireFeedbackRead(replacement, course, assignment, progress, targetEnrollment, Optional.empty());
        check(policy.canViewAssignment(student, course, assignment, Optional.of(enrollment), Optional.of(progress),
                Optional.empty()), "Own progress supports historical access after cancellation and archive");
        denied(COURSE_ARCHIVED, () -> policy.requireActiveCourse(course));
        denied(CONFLICT, () -> policy.requirePublished(assignment));
        student.disable();
        denied(ACCOUNT_DISABLED, () -> policy.requireActive(student));
        denied(ACCOUNT_DISABLED, () -> policy.requireFeedbackRead(student, course, assignment, progress,
                targetEnrollment, Optional.empty()));
        checkProfileApi();
        System.out.println("Passed focused Application access-policy and profile API checks.");
    }

    private static void checkProfileApi() {
        checkFields(AccountService.Details.class, "email", "fullName", "phone");
        checkFields(AccountService.StudentProfileChanges.class, "major", "degree", "year", "className");
        checkFields(AccountService.LecturerProfileChanges.class, "department", "title", "office");
        checkFields(AccountService.AdministratorProfileChanges.class, "department", "position");
        var passwordOperations = Arrays.stream(AccountService.class.getDeclaredMethods())
                .filter(method -> java.lang.reflect.Modifier.isPublic(method.getModifiers()))
                .filter(method -> method.getName().toLowerCase(java.util.Locale.ROOT).contains("password")).toList();
        check(passwordOperations.size() == 1 && passwordOperations.getFirst().getName().equals("changePassword")
                        && List.of(passwordOperations.getFirst().getParameterTypes()).equals(
                                List.of(Actor.class, String.class, String.class)),
                "The password operation must require the acting owner's current password and accept no target account");
    }

    private static void checkFields(Class<? extends Record> type, String... expected) {
        check(Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList().equals(List.of(expected)),
                "Only approved editable fields may appear in " + type.getSimpleName());
    }

    private static UserAccount account(long id, Role role) {
        return new UserAccount(new UserId(id), new Username("account" + id), new EmailAddress("a" + id + "@test"),
                new PasswordHash("fixture-only"), "Account " + id, role, NOW, null, AccountStatus.ACTIVE);
    }

    private static void denied(ApplicationErrorCode code, Runnable operation) {
        var error = expect(ApplicationException.class, operation);
        check(error.code() == code, "Expected " + code + ", got " + error.code());
    }
}

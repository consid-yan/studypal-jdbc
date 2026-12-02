package com.studypal;

import com.studypal.application.access.Actor;
import com.studypal.application.account.AccountService;
import com.studypal.application.account.AccountService.AdministratorProfileChanges;
import com.studypal.application.account.AccountService.LecturerProfileChanges;
import com.studypal.application.account.AccountService.StudentProfileChanges;
import com.studypal.application.account.port.StudentRepository;
import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.assignment.AssignmentFeedbackService;
import com.studypal.application.assignment.AssignmentService;
import com.studypal.application.assignment.LearningStepService;
import com.studypal.application.assignment.port.AssignmentFeedbackRepository;
import com.studypal.application.course.port.CourseRepository;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.major.MajorService;
import com.studypal.application.major.port.MajorRepository;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.AssignmentFeedback;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.user.Department;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.PhoneNumber;
import com.studypal.domain.model.user.account.UserAccount;
import com.studypal.domain.model.user.lecturer.AcademicTitle;
import com.studypal.domain.model.user.student.DegreeLevel;
import com.studypal.domain.model.user.student.YearOfStudy;

import java.security.SecureRandom;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;

import static com.studypal.ApplicationMySqlFixture.*;
import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.application.error.ApplicationErrorCode.*;
import static com.studypal.application.transaction.LockMode.*;

public final class ApplicationPolicyMySqlChecks {
    private static final Actor ASSISTANT = actor(8);

    public static void main(String[] args) {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use a disposable MySQL schema with demo fixtures");
        var f = new ApplicationMySqlFixture();
        profilePermissions(f);
        profileRollback(f);
        administratorDisablement(f);
        majorDeletion(f);
        feedbackVisibility(f);
        feedbackRevocation(f);
        feedbackReassignment(f);
        System.out.println("Passed P01 and P02 isolated MySQL checks, including seven ordered race outcomes.");
    }

    private static void profilePermissions(ApplicationMySqlFixture f) {
        UserId studentId = STUDENT.userId();
        var studentAccount = f.users.findById(studentId).orElseThrow();
        var lecturerAccount = f.users.findById(LECTURER.userId()).orElseThrow();
        var adminAccount = f.users.findById(ADMIN.userId()).orElseThrow();
        var studentNumber = f.accounts.studentProfile(STUDENT).studentNo();
        var lecturerNumber = f.accounts.lecturerProfile(LECTURER).employeeNo();
        var adminNumber = f.accounts.administratorProfile(ADMIN).adminNo();
        var self = new AccountService.Details(new EmailAddress("owner@application.test"), "Student Owner",
                new PhoneNumber("+1 202-555-0210"));
        f.accounts.updateProfile(STUDENT, self);
        checkDetails(f, studentId, self);
        var administrative = new AccountService.Details(new EmailAddress("contact@application.test"), "Admin Edit",
                new PhoneNumber("+1 202-555-0211"));
        f.accounts.updateAccountDetails(ADMIN, studentId, administrative);
        checkDetails(f, studentId, administrative);

        var major = f.majorService.create(ADMIN, "Profile policy major");
        var studentUpdate = new StudentProfileChanges(major.id(), DegreeLevel.MASTER, new YearOfStudy(3), "M3");
        var graduatedContact = details("new-student-contact");
        f.accounts.updateStudentProfile(ADMIN, studentId, graduatedContact, studentUpdate);
        checkDetails(f, studentId, graduatedContact);
        var student = f.accounts.studentProfile(STUDENT);
        check(student.studentNo().equals(studentNumber) && student.majorId().equals(major.id())
                        && student.degreeLevel() == DegreeLevel.MASTER && student.yearOfStudy().value() == 3
                        && student.className().equals("M3"), "Student profile fields and immutable business number");
        var department = new Department("Policy Audit Department");
        var lecturerContact = details("new-lecturer-contact");
        f.accounts.updateLecturerProfile(ADMIN, LECTURER.userId(), lecturerContact,
                new LecturerProfileChanges(department, AcademicTitle.PROFESSOR, "Building A"));
        checkDetails(f, LECTURER.userId(), lecturerContact);
        var lecturer = f.accounts.lecturerProfile(LECTURER);
        check(lecturer.employeeNo().equals(lecturerNumber) && lecturer.department().equals(department)
                        && lecturer.title() == AcademicTitle.PROFESSOR && lecturer.office().equals("Building A"),
                "Lecturer profile fields and immutable business number");
        var adminContact = details("new-administrator-contact");
        f.accounts.updateAdministratorProfile(ADMIN, ADMIN.userId(), adminContact,
                new AdministratorProfileChanges(department, "Operations"));
        checkDetails(f, ADMIN.userId(), adminContact);
        var admin = f.accounts.administratorProfile(ADMIN);
        check(admin.adminNo().equals(adminNumber) && admin.department().equals(department)
                        && admin.position().equals("Operations"), "Administrator profile fields and immutable number");
        for (UserAccount original : List.of(studentAccount, lecturerAccount, adminAccount)) {
            var current = f.users.findById(original.getId()).orElseThrow();
            check(current.getId().equals(original.getId()) && current.getUsername().equals(original.getUsername())
                            && current.getRole() == original.getRole() && current.getCreatedAt().equals(original.getCreatedAt())
                            && current.getPasswordHash().equals(original.getPasswordHash()),
                    "Profile writes preserve account identity and credentials");
        }

        fails(ACCESS_DENIED, () -> f.accounts.updateAccountDetails(STUDENT, LECTURER.userId(), self));
        fails(ACCESS_DENIED, () -> f.accounts.updateStudentProfile(STUDENT, studentId, self, studentUpdate));
        fails(ACCESS_DENIED, () -> f.accounts.updateLecturerProfile(LECTURER, LECTURER.userId(), self,
                new LecturerProfileChanges(department, null, null)));
        fails(ACCESS_DENIED, () -> f.accounts.updateStudentProfile(ADMIN, LECTURER.userId(), self, studentUpdate));
        fails(ACCESS_DENIED, () -> f.accounts.updateLecturerProfile(ADMIN, studentId, self,
                new LecturerProfileChanges(department, null, null)));
        fails(ACCESS_DENIED, () -> f.accounts.updateAdministratorProfile(ADMIN, studentId, self,
                new AdministratorProfileChanges(department, null)));
        fails(INVALID_CREDENTIALS, () -> f.accounts.changePassword(ADMIN, "wrong password", PASSWORD));
        fails(RESOURCE_NOT_FOUND, () -> f.accounts.updateStudentProfile(ADMIN, studentId, self,
                new StudentProfileChanges(new MajorId(999_999), DegreeLevel.MASTER, new YearOfStudy(3), null)));
        fails(DUPLICATE_RESOURCE, () -> f.accounts.updateStudentProfile(ADMIN, studentId,
                new AccountService.Details(lecturerContact.email(), "Duplicate email", null), studentUpdate));
        check(f.accounts.studentProfile(STUDENT).equals(student), "Denied edits must preserve the student profile");
        checkDetails(f, studentId, graduatedContact);
    }

    private static void profileRollback(ApplicationMySqlFixture f) {
        var original = f.accounts.studentProfile(STUDENT);
        var account = f.accounts.profile(STUDENT);
        var changed = details("failed-profile-rollback");
        var port = after(StudentRepository.class, f.students, "update", args -> true, () -> {
            checkDetails(f, STUDENT.userId(), changed);
            check(f.students.findById(STUDENT.userId()).orElseThrow().className().equals("Expected rollback"),
                    "Both database writes must be visible inside their transaction");
            throw new ApplicationException(CONFLICT, "Synthetic failure after both writes");
        });
        var service = f.accounts(f.users, port, f.courses, f.passwords);
        fails(CONFLICT, () -> service.updateStudentProfile(ADMIN, STUDENT.userId(), changed,
                new StudentProfileChanges(original.majorId(), original.degreeLevel(), original.yearOfStudy(),
                        "Expected rollback")));
        check(f.accounts.profile(STUDENT).equals(account) && f.accounts.studentProfile(STUDENT).equals(original),
                "The account and role profile must roll back together");
    }

    private static void administratorDisablement(ApplicationMySqlFixture f) {
        var editor = f.createAdmin("profile-editor", 87_001);
        UserId editorId = editor.userId();
        UserId target = STUDENT.userId();
        var initial = f.accounts.profile(STUDENT);
        var initialRole = f.accounts.studentProfile(STUDENT);
        var changes = new StudentProfileChanges(initialRole.majorId(), initialRole.degreeLevel(),
                initialRole.yearOfStudy(), "Concurrent editor");
        var disabled = new Gate();
        var editorAtLock = new CountDownLatch(1);
        var disablePort = after(UserAccountRepository.class, f.users, "update", args ->
                ((UserAccount) args[0]).getId().equals(editorId), disabled::pauseOnce);
        var editPort = before(UserAccountRepository.class, f.users, "lockById", args ->
                args[0].equals(editorId) && args[1] == SHARED, editorAtLock::countDown);
        race(disabled, () -> f.accounts(disablePort, f.students, f.courses, f.passwords).disable(ADMIN, editorId),
                editorAtLock, () -> fails(ACCOUNT_DISABLED, () -> f.accounts(editPort, f.students, f.courses, f.passwords)
                        .updateStudentProfile(editor, target, details("disabled-editor"), changes)));
        check(f.accounts.profile(STUDENT).equals(initial) && f.accounts.studentProfile(STUDENT).equals(initialRole),
                "An editor disabled before authorization cannot write either record");

        f.accounts.enable(ADMIN, editorId);
        var authorizedEdit = new Gate();
        var disableAtFirstLock = new CountDownLatch(1);
        var updating = after(StudentRepository.class, f.students, "update", args -> true, authorizedEdit::pauseOnce);
        var disabling = before(UserAccountRepository.class, f.users, "lockById", args ->
                args[0].equals(ADMIN.userId()) && args[1] == EXCLUSIVE, disableAtFirstLock::countDown);
        var permitted = details("permitted-editor");
        race(authorizedEdit, () -> f.accounts(f.users, updating, f.courses, f.passwords)
                        .updateStudentProfile(editor, target, permitted, changes), disableAtFirstLock,
                () -> f.accounts(disabling, f.students, f.courses, f.passwords).disable(ADMIN, editorId));
        checkDetails(f, target, permitted);
        check(f.accounts.studentProfile(STUDENT).className().equals(changes.className()),
                "An already-authorized update commits before disablement");
        fails(ACCOUNT_DISABLED, () -> f.accounts.updateAccountDetails(editor, target, initialDetails(initial)));
    }

    private static void majorDeletion(ApplicationMySqlFixture f) {
        var initial = f.accounts.profile(STUDENT);
        var initialRole = f.accounts.studentProfile(STUDENT);
        var removed = f.majorService.create(ADMIN, "Major race deletion winner");
        var atWrite = new Gate();
        var writing = before(StudentRepository.class, f.students, "update", args -> true, atWrite::pauseOnce);
        race(atWrite, () -> fails(CONFLICT, () -> f.accounts(f.users, writing, f.courses, f.passwords)
                        .updateStudentProfile(ADMIN, STUDENT.userId(), details("failed-major-change"),
                                new StudentProfileChanges(removed.id(), DegreeLevel.MASTER, new YearOfStudy(4), null))),
                null, () -> f.majorService.remove(ADMIN, removed.id()));
        check(f.accounts.profile(STUDENT).equals(initial) && f.accounts.studentProfile(STUDENT).equals(initialRole)
                        && f.majors.findById(removed.id()).isEmpty(), "A deleted Major rolls back the conflicting profile edit");

        var retained = f.majorService.create(ADMIN, "Major race profile winner");
        var written = new Gate();
        var deleting = new CountDownLatch(1);
        var writtenPort = after(StudentRepository.class, f.students, "update", args -> true, written::pauseOnce);
        var deletingPort = before(MajorRepository.class, f.majors, "deleteById", args ->
                args[0].equals(retained.id()), deleting::countDown);
        var majorService = new MajorService(f.transactions, f.users, deletingPort, f.policy);
        race(written, () -> f.accounts(f.users, writtenPort, f.courses, f.passwords).updateStudentProfile(ADMIN,
                        STUDENT.userId(), initialDetails(initial), new StudentProfileChanges(retained.id(),
                                DegreeLevel.MASTER, new YearOfStudy(4), null)), deleting,
                () -> fails(CONFLICT, () -> majorService.remove(ADMIN, retained.id())));
        check(f.accounts.studentProfile(STUDENT).majorId().equals(retained.id()) && f.majors.findById(retained.id()).isPresent(),
                "A committed profile reference prevents Major deletion");
    }

    private static void feedbackVisibility(ApplicationMySqlFixture f) {
        var course = f.openCourse();
        var invite = f.invite(course);
        f.membership.joinCourse(STUDENT, invite);
        f.membership.joinCourse(SECOND_STUDENT, invite);
        var assignment = f.publish(course);
        var secondAssignment = f.publish(course);
        var progress = f.progressFor(assignment, STUDENT).getId();
        var secondProgress = f.progressFor(secondAssignment, STUDENT).getId();
        var assistant = ASSISTANT;
        f.membership.appointTeachingAssistant(LECTURER, course, assistant.userId());
        var assistantDraft = f.assignmentService.createDraft(assistant, course, DRAFT).getId();
        f.assignmentService.deleteDraft(assistant, assistantDraft);
        check(f.assignments.findById(assistantDraft).isEmpty(), "A current assistant can delete their own draft");
        fails(ACCESS_DENIED, () -> f.assignmentService.revisePublished(assistant, assignment, DRAFT));
        fails(ACCESS_DENIED, () -> f.assignmentService.cancel(assistant, assignment));
        f.progressService.updateNotes(STUDENT, progress, "Owner-only notes");
        var step = f.stepService.create(STUDENT, progress, new LearningStepService.Details("Owner-only step", null), null, null);
        var byAssistant = f.feedbackService.create(assistant, progress, "Assistant feedback");
        f.progressService.markInProgress(STUDENT, progress);
        var byLecturer = f.feedbackService.create(LECTURER, progress, "Lecturer feedback");
        check(f.progressService.complete(STUDENT, secondProgress).overdue(), "Late completion is permitted and recorded");
        f.assignmentService.revisePublished(LECTURER, secondAssignment,
                new AssignmentService.Requirements("Extended assignment", null, NOW, ImportanceLevel.HIGH));
        check(!f.progressService.getOwn(STUDENT, secondProgress).overdue(),
                "An extension can make existing completion exactly on time");
        var stillPublished = f.feedbackService.create(LECTURER, secondProgress, "Feedback for archived course");
        var expected = List.of(byAssistant, byLecturer);
        for (var actor : List.of(STUDENT, LECTURER, assistant)) {
            checkFeedback(f, actor, progress, expected);
        }
        for (var actor : List.of(SECOND_STUDENT, ADMIN, SECOND_LECTURER)) {
            fails(ACCESS_DENIED, () -> f.feedbackService.listForProgress(actor, progress));
        }
        for (var staff : List.of(LECTURER, assistant)) {
            fails(ACCESS_DENIED, () -> f.progressService.getOwn(staff, progress));
            fails(ACCESS_DENIED, () -> f.stepService.list(staff, progress));
            check(!f.progressService.inspectForTeaching(staff, progress).toString().contains("Owner-only notes"),
                    "Teaching projections must omit private notes");
        }
        f.accounts.disable(ADMIN, assistant.userId());
        fails(ACCOUNT_DISABLED, () -> f.feedbackService.listForProgress(assistant, progress));
        f.accounts.enable(ADMIN, assistant.userId());
        f.accounts.disable(ADMIN, STUDENT.userId());
        fails(ACCOUNT_DISABLED, () -> f.feedbackService.listForProgress(STUDENT, progress));
        var disabledContact = details("disabled-target-contact");
        check(f.accounts.updateAccountDetails(ADMIN, STUDENT.userId(), disabledContact).status() == AccountStatus.DISABLED,
                "An active administrator may edit a disabled account while preserving its status");
        checkDetails(f, STUDENT.userId(), disabledContact);
        checkFeedback(f, LECTURER, progress, expected);
        f.accounts.enable(ADMIN, STUDENT.userId());

        f.membership.withdrawFromCourse(STUDENT, course);
        requireHistoricalFeedback(f, progress, expected, assistant);
        check(f.analytics.studentAssignments(STUDENT).stream().noneMatch(row -> row.courseId().equals(course))
                        && f.analytics.studentCourseProgress(STUDENT).stream().noneMatch(row -> row.courseId().equals(course))
                        && f.analytics.assignmentProgress(LECTURER, assignment).activeEnrollmentCount() == 1,
                "Withdrawal excludes the student's published progress from current statistics");
        fails(NOT_ENROLLED, () -> f.feedbackService.revise(LECTURER, byLecturer.getId(), "Withdrawn edit"));
        f.membership.joinCourse(STUDENT, invite);
        f.membership.removeStudent(LECTURER, course, STUDENT.userId());
        requireHistoricalFeedback(f, progress, expected, assistant);
        fails(NOT_ENROLLED, () -> f.feedbackService.delete(LECTURER, byLecturer.getId()));
        f.membership.reinstateStudent(LECTURER, course, STUDENT.userId());
        f.assignmentService.cancel(LECTURER, assignment);
        requireHistoricalFeedback(f, progress, expected, assistant);
        check(f.analytics.studentAssignments(STUDENT).stream().noneMatch(row -> row.assignmentId().equals(assignment))
                        && f.analytics.studentAssignments(STUDENT).stream().anyMatch(row -> row.assignmentId().equals(secondAssignment)),
                "Cancellation excludes only the cancelled assignment for an active learner");
        fails(CONFLICT, () -> f.analytics.assignmentProgress(LECTURER, assignment));
        fails(CONFLICT, () -> f.feedbackService.revise(LECTURER, byLecturer.getId(), "Cancelled edit"));
        f.courseService.archive(LECTURER, course);
        requireHistoricalFeedback(f, secondProgress, List.of(stillPublished), assistant);
        requireHistoricalFeedback(f, progress, expected, assistant);
        check(f.feedbackService.listAuthored(LECTURER, progress).stream().map(AssignmentFeedback::getId).toList()
                        .equals(List.of(byLecturer.getId())), "A lecturer can filter historical feedback to their own authorship");
        fails(ACCESS_DENIED, () -> f.feedbackService.listAuthored(assistant, progress));
        fails(COURSE_ARCHIVED, () -> f.feedbackService.create(LECTURER, secondProgress, "Archived create"));
        fails(COURSE_ARCHIVED, () -> f.feedbackService.delete(LECTURER, stillPublished.getId()));
        check(f.stepService.list(STUDENT, progress).getFirst().getId().equals(step.getId())
                        && f.progressService.getOwn(STUDENT, progress).progress().getNotes().orElseThrow().equals("Owner-only notes")
                        && f.progress.findById(progress).orElseThrow().getStatus() == ProgressStatus.IN_PROGRESS,
                "Feedback access and archive preserve private learning data");
        var archivedLecturer = f.createLecturer("archived-lecturer", 87_002);
        var archivedCourse = f.openCourse();
        var archivedProgress = f.enrollAndPublish(archivedCourse);
        var archivedFeedback = f.feedbackService.create(LECTURER, archivedProgress, "Retained lecturer feedback");
        f.courseService.reassignLecturer(ADMIN, archivedCourse, archivedLecturer.userId());
        f.courseService.archive(archivedLecturer, archivedCourse);
        checkFeedback(f, archivedLecturer, archivedProgress, List.of(archivedFeedback));
        f.accounts.disable(ADMIN, archivedLecturer.userId());
        fails(ACCOUNT_DISABLED, () -> f.feedbackService.listForProgress(archivedLecturer, archivedProgress));
    }

    private static void feedbackRevocation(ApplicationMySqlFixture f) {
        var course = f.openCourse();
        var progress = f.enrollAndPublish(course);
        var assistant = ASSISTANT;
        f.membership.appointTeachingAssistant(LECTURER, course, assistant.userId());
        var feedback = f.feedbackService.create(assistant, progress, "The assistant’s original feedback");

        var read = new Gate();
        var beforeRevoke = new CountDownLatch(1);
        var feedbackPort = before(AssignmentFeedbackRepository.class, f.feedback, "findByAssignmentProgressId",
                args -> args[0].equals(progress), read::pauseOnce);
        var reading = new AssignmentFeedbackService(f.transactions, f.records, feedbackPort, f.policy, CLOCK);
        var revoking = f.membership(f.users, before(CourseRepository.class, f.courses, "lockById", args ->
                args[0].equals(course) && args[1] == EXCLUSIVE, beforeRevoke::countDown));
        race(read, () -> check(reading.listForProgress(assistant, progress).size() == 1,
                        "Already-authorized retrieval can complete before revocation"), beforeRevoke,
                () -> revoking.revokeTeachingAssistant(LECTURER, course, assistant.userId()));
        fails(ACCESS_DENIED, () -> f.feedbackService.listForProgress(assistant, progress));
        checkFeedback(f, LECTURER, progress, List.of(feedback));

        f.membership.appointTeachingAssistant(LECTURER, course, assistant.userId());
        var revoke = new Gate();
        var beforeRead = new CountDownLatch(1);
        var revoked = f.membership(f.users, after(CourseRepository.class, f.courses, "lockById", args ->
                args[0].equals(course) && args[1] == EXCLUSIVE, revoke::pauseOnce));
        var waitingReader = f.feedback(f.users, before(CourseRepository.class, f.courses, "lockById", args ->
                args[0].equals(course) && args[1] == SHARED, beforeRead::countDown), f.assignments);
        race(revoke, () -> revoked.revokeTeachingAssistant(LECTURER, course, assistant.userId()), beforeRead,
                () -> fails(ACCESS_DENIED, () -> waitingReader.listForProgress(assistant, progress)));
        fails(ACCESS_DENIED, () -> f.feedbackService.delete(assistant, feedback.getId()));
        checkFeedback(f, STUDENT, progress, List.of(feedback));
    }

    private static void feedbackReassignment(ApplicationMySqlFixture f) {
        var course = f.openCourse();
        var progress = f.enrollAndPublish(course);
        var feedback = f.feedbackService.create(LECTURER, progress, "Former lecturer feedback");
        var reassigned = new Gate();
        var beforeRead = new CountDownLatch(1);
        var coursePort = after(CourseRepository.class, f.courses, "update", args -> true, reassigned::pauseOnce);
        var reader = f.feedback(f.users, before(CourseRepository.class, f.courses, "lockById", args ->
                args[0].equals(course) && args[1] == SHARED, beforeRead::countDown), f.assignments);
        race(reassigned, () -> f.courses(f.users, coursePort, new SecureRandom())
                        .reassignLecturer(ADMIN, course, SECOND_LECTURER.userId()), beforeRead,
                () -> fails(ACCESS_DENIED, () -> reader.listForProgress(LECTURER, progress)));
        fails(ACCESS_DENIED, () -> f.feedbackService.revise(LECTURER, feedback.getId(), "Former lecturer edit"));
        fails(ACCESS_DENIED, () -> f.feedbackService.delete(SECOND_LECTURER, feedback.getId()));
        checkFeedback(f, SECOND_LECTURER, progress, List.of(feedback));
    }

    private static void requireHistoricalFeedback(ApplicationMySqlFixture f, AssignmentProgressId progress,
                                                  List<AssignmentFeedback> expected, Actor assistant) {
        checkFeedback(f, STUDENT, progress, expected);
        checkFeedback(f, LECTURER, progress, expected);
        fails(ACCESS_DENIED, () -> f.feedbackService.listForProgress(assistant, progress));
    }

    private static void checkFeedback(ApplicationMySqlFixture f, Actor viewer,
                                      AssignmentProgressId progress, List<AssignmentFeedback> expected) {
        var actual = f.feedbackService.listForProgress(viewer, progress);
        check(actual.stream().map(AssignmentFeedback::getId).toList()
                        .equals(expected.stream().map(AssignmentFeedback::getId).toList()), "Unexpected feedback visibility");
    }

    private static AccountService.Details initialDetails(AccountService.Profile profile) {
        return new AccountService.Details(profile.email(), profile.fullName(), profile.phone().orElse(null));
    }

    private static void checkDetails(ApplicationMySqlFixture f, UserId accountId, AccountService.Details expected) {
        var value = f.users.findById(accountId).orElseThrow();
        check(value.getEmail().equals(expected.email()) && value.getFullName().equals(expected.fullName())
                        && Objects.equals(value.getPhone().orElse(null), expected.phone()), "Account details did not match");
    }
}

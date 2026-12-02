package com.studypal;

import com.studypal.application.account.port.PasswordHasher;
import com.studypal.application.account.AccountService;
import com.studypal.application.account.AuthenticationService;
import com.studypal.application.assignment.AssignmentProgressInitializer;
import com.studypal.application.assignment.AssignmentService;
import com.studypal.application.assignment.LearningStepService;
import com.studypal.application.assignment.port.AssignmentProgressRepository;
import com.studypal.application.assignment.port.LearningStepRepository;
import com.studypal.application.assignment.port.LearningStepSuggestion;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.course.InvitationCode;
import com.studypal.domain.model.user.account.PasswordHash;
import com.studypal.domain.model.user.account.Role;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static com.studypal.ApplicationMySqlFixture.*;
import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.JdbcTransactionChecks.expect;
import static com.studypal.application.error.ApplicationErrorCode.*;
import static com.studypal.application.transaction.LockMode.EXCLUSIVE;
import static com.studypal.domain.model.assignment.AssignmentStatus.CANCELLED;
import static com.studypal.domain.model.assignment.AssignmentStatus.DRAFT;
import static com.studypal.domain.model.assignment.ProgressStatus.*;

public final class ApplicationServiceMySqlChecks {
    public static void main(String[] args) {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use a disposable schema with demo fixtures");
        var fixture = new ApplicationMySqlFixture();
        accountsAndMajors(fixture);
        coursesAndMembership(fixture);
        assignmentLifecycle(fixture);
        learningFeedbackAndAnalytics(fixture);
        System.out.println("Passed StudyPal application service MySQL business checks.");
        new ApplicationConcurrencyMySqlChecks(fixture).run();
    }

    private static void accountsAndMajors(ApplicationMySqlFixture f) {
        var created = f.accounts.createStudent(ADMIN, username("learner"), details("learner"), PASSWORD,
                student(900001, MAJOR));
        var learner = created.identity().actor();
        check(created.identity().role() == Role.STUDENT && f.accounts.studentProfile(learner).studentNo().value() == 900001,
                "The independent student number must survive account creation");
        check(f.auth.authenticate(username("learner").value().toUpperCase(Locale.ROOT), PASSWORD).actor().equals(learner),
                "Username authentication must use database collation");
        check(f.auth.authenticate(details("learner").email().value(), PASSWORD).actor().equals(learner),
                "Email authentication must resolve the same identity");
        fails(INVALID_CREDENTIALS, () -> f.auth.authenticate(username("learner").value(), "invalid"));
        fails(ACCESS_DENIED, () -> f.accounts.createStudent(learner, username("unauthorized"),
                details("unauthorized"), PASSWORD, student(900002, MAJOR)));
        fails(DUPLICATE_RESOURCE, () -> f.accounts.createStudent(ADMIN, username("duplicate"), details("duplicate"),
                PASSWORD, student(900001, MAJOR)));
        fails(RESOURCE_NOT_FOUND, () -> f.accounts.createStudent(ADMIN, username("no-major"), details("no-major"),
                PASSWORD, student(900002, new MajorId(99001))));
        check(f.users.findByUsername(username("duplicate")).isEmpty()
                        && f.users.findByUsername(username("no-major")).isEmpty(),
                "A failed profile must roll back its account");

        var profile = f.accounts.updateProfile(learner, details("renamed"));
        check(profile.identity().equals(created.identity()) && profile.createdAt().equals(created.createdAt()),
                "Account identifiers, role, username and creation time must stay immutable");
        fails(INVALID_CREDENTIALS, () -> f.accounts.changePassword(learner, "wrong", "replacement"));
        var originalSession = f.auth.authenticateSession(username("learner").value(), PASSWORD);
        check(f.auth.revalidateSession(learner.userId(), originalSession.credentialVersion()).equals(learner),
                "Current credential admits a protected request");
        var gatedHasher = checkingHasher(f, new Gate());
        var auth = new AuthenticationService(f.transactions, f.users, gatedHasher.hasher(), f.policy);
        race(gatedHasher.gate(), () -> fails(INVALID_CREDENTIALS,
                        () -> auth.authenticate(details("renamed").email().value(), PASSWORD)),
                null, () -> f.accounts.changePassword(learner, PASSWORD, "replacement"));
        check(f.auth.authenticate(username("learner").value(), "replacement").actor().equals(learner),
                "Credential revalidation must reject a concurrent password replacement");
        fails(UNAUTHENTICATED, () -> f.auth.revalidateSession(learner.userId(), originalSession.credentialVersion()));
        var replacementSession = f.auth.authenticateSession(username("learner").value(), "replacement");
        var another = checkingHasher(f, new Gate());
        var accountService = f.accounts(f.users, f.students, f.courses, another.hasher());
        race(another.gate(), () -> fails(CONFLICT,
                        () -> accountService.changePassword(learner, "replacement", "losing-change")),
                null, () -> {
                    check(f.auth.revalidateSession(learner.userId(), replacementSession.credentialVersion())
                            .equals(learner), "Session is current before the winning password change commits");
                    f.accounts.changePassword(learner, "replacement", "winning-change");
                    fails(UNAUTHENTICATED,
                            () -> f.auth.revalidateSession(learner.userId(), replacementSession.credentialVersion()));
                });
        check(f.auth.authenticate(username("learner").value(), "winning-change").actor().equals(learner),
                "A stale self-service password change must not overwrite the new credential");
        f.accounts.disable(ADMIN, learner.userId());
        fails(INVALID_CREDENTIALS, () -> f.auth.authenticate(username("learner").value(), "winning-change"));
        fails(ACCOUNT_DISABLED, () -> f.auth.currentIdentity(learner));
        check(f.students.findById(learner.userId()).isPresent(), "Disablement must preserve the role profile");
        f.accounts.enable(ADMIN, learner.userId());
        f.transactions.inTransaction(() -> {
            var stored = f.users.lockById(learner.userId(), EXCLUSIVE).orElseThrow();
            stored.changePassword(new PasswordHash("malformed-test-encoding"));
            f.users.update(stored);
        });
        fails(PERSISTENCE_FAILURE, () -> f.auth.authenticate(username("learner").value(), "winning-change"));
        f.accounts.disable(ADMIN, learner.userId());

        fails(ACCESS_DENIED, () -> f.accounts.disable(ADMIN, ADMIN.userId()));
        fails(CONFLICT, () -> f.accounts.disable(ADMIN, LECTURER.userId()));
        var formerLecturer = f.createLecturer("archived-former", 900003);
        var archived = f.courseService.create(formerLecturer, formerLecturer.userId(), CODE, COURSE_DETAILS).id();
        f.courseService.archive(formerLecturer, archived);
        f.accounts.disable(ADMIN, formerLecturer.userId());
        check(f.courses.findById(archived).orElseThrow().getLecturerId().equals(formerLecturer.userId()),
                "An archived course can keep its disabled lecturer");
        var duplicate = f.majorService.create(ADMIN, f.majorService.get(STUDENT, MAJOR).name());
        check(f.majorService.list(LECTURER).contains(duplicate), "Directory reads and repeated names are permitted");
        check(f.majorService.rename(ADMIN, duplicate.id(), "Renamed").id().equals(duplicate.id()),
                "Renaming must preserve MajorId");
        expect(DomainException.class, () -> f.majorService.create(ADMIN, "  "));
        fails(ACCESS_DENIED, () -> f.majorService.remove(STUDENT, duplicate.id()));
        fails(CONFLICT, () -> f.majorService.remove(ADMIN, MAJOR));
        f.majorService.remove(ADMIN, duplicate.id());
        fails(RESOURCE_NOT_FOUND, () -> f.majorService.get(STUDENT, duplicate.id()));
    }

    private record GatedHasher(PasswordHasher hasher, Gate gate) { }

    private static GatedHasher checkingHasher(ApplicationMySqlFixture f, Gate gate) {
        return new GatedHasher(new PasswordHasher() {
            @Override
            public PasswordHash hash(String password) {
                f.transactions.requireNoTransaction();
                return f.passwords.hash(password);
            }

            @Override
            public boolean verify(String password, PasswordHash hash) {
                f.transactions.requireNoTransaction();
                gate.pauseOnce();
                return f.passwords.verify(password, hash);
            }

            @Override public void verifyDummy(String password) {
                f.transactions.requireNoTransaction();
                f.passwords.verifyDummy(password);
            }

            @Override public String credentialVersion(PasswordHash hash) {
                return f.passwords.credentialVersion(hash);
            }
        }, gate);
    }

    private static void coursesAndMembership(ApplicationMySqlFixture f) {
        var first = f.openCourse();
        var second = f.courseService.create(ADMIN, LECTURER.userId(), CODE, COURSE_DETAILS).id();
        check(f.courseService.findByCode(ADMIN, CODE).size() == 3
                        && f.courseService.findByCode(LECTURER, CODE).size() == 2
                        && f.courseService.findByCode(STUDENT, CODE).isEmpty(),
                "Code lookup must return every instance within the actor's scope");
        fails(ACCESS_DENIED, () -> f.courseService.generateInvitation(ADMIN, first, null));

        AtomicInteger entropyCalls = new AtomicInteger();
        SecureRandom syntheticRandom = new SecureRandom() {
            @Override
            public void nextBytes(byte[] bytes) {
                int draw = entropyCalls.getAndIncrement();
                Arrays.fill(bytes, (byte) (draw < 2 ? 44 : draw + 53));
            }
        };
        var invitations = f.courses(f.users, f.courses, syntheticRandom);
        var expiring = invitations.generateInvitation(LECTURER, first, NOW);
        var reused = invitations.generateInvitation(LECTURER, second, null);
        check(!expiring.code().equals(reused.code()) && entropyCalls.get() == 3,
                "Invitation generation must retry a collision");
        fails(RESOURCE_NOT_FOUND, () -> f.membership.joinCourse(STUDENT, expiring.code()));
        var code = invitations.replaceInvitation(LECTURER, first, NOW.plusSeconds(1)).code();
        var caseVariant = new InvitationCode(code.value().equals(code.value().toLowerCase(Locale.ROOT))
                ? code.value().toUpperCase(Locale.ROOT) : code.value().toLowerCase(Locale.ROOT));
        fails(RESOURCE_NOT_FOUND, () -> f.membership.joinCourse(STUDENT, caseVariant));
        fails(RESOURCE_NOT_FOUND, () -> f.membership.joinCourse(STUDENT, expiring.code()));
        var assignment = f.publish(first);
        var joined = f.membership.joinCourse(STUDENT, code);
        f.membership.joinCourse(SECOND_STUDENT, code);
        var progress = f.progressFor(assignment, STUDENT);
        check(progress.getStatus() == NOT_STARTED && f.stepService.list(STUDENT, progress.getId()).isEmpty(),
                "Enrollment must initialize formal progress without steps");
        f.progressService.updateNotes(STUDENT, progress.getId(), "Personal work");
        fails(ALREADY_ENROLLED, () -> f.membership.joinCourse(STUDENT, code));
        fails(CONFLICT, () -> f.membership.appointTeachingAssistant(LECTURER, first, STUDENT.userId()));
        f.membership.withdrawFromCourse(STUDENT, first);
        f.membership.appointTeachingAssistant(LECTURER, first, STUDENT.userId());
        fails(CONFLICT, () -> f.membership.joinCourse(STUDENT, code));
        f.membership.revokeTeachingAssistant(LECTURER, first, STUDENT.userId());
        var rejoined = f.membership.joinCourse(STUDENT, code);
        check(rejoined.id().equals(joined.id()) && rejoined.enrolledAt().equals(joined.enrolledAt())
                        && rejoined.deactivatedAt().isEmpty(), "Rejoin must reactivate the original enrollment");
        f.membership.removeStudent(LECTURER, first, STUDENT.userId());
        fails(CONFLICT, () -> f.membership.joinCourse(STUDENT, code));
        var reinstated = f.membership.reinstateStudent(ADMIN, first, STUDENT.userId());
        check(reinstated.id().equals(joined.id()) && reinstated.deactivatedAt().isEmpty()
                        && f.progressFor(assignment, STUDENT).getNotes().orElseThrow().equals("Personal work"),
                "Reinstatement must preserve enrollment and existing progress");

        f.courseService.revokeInvitation(LECTURER, first);
        fails(RESOURCE_NOT_FOUND, () -> f.membership.joinCourse(actor(6), code));
        f.invite(first);
        f.courseService.archive(LECTURER, first);
        check(f.courseService.invitation(LECTURER, first).isEmpty(), "Archiving clears the invitation");
        fails(COURSE_ARCHIVED, () -> f.courseService.update(LECTURER, first, COURSE_DETAILS));
        fails(COURSE_ARCHIVED, () -> f.courseService.reassignLecturer(ADMIN, first, SECOND_LECTURER.userId()));
        fails(COURSE_ARCHIVED, () -> f.membership.withdrawFromCourse(STUDENT, first));
        fails(COURSE_ARCHIVED, () -> f.membership.appointTeachingAssistant(LECTURER, first, actor(6).userId()));
        fails(COURSE_ARCHIVED, () -> f.assignmentService.createDraft(LECTURER, first, ApplicationMySqlFixture.DRAFT));
        fails(COURSE_ARCHIVED, () -> f.progressService.complete(STUDENT, progress.getId()));

        f.courseService.reassignLecturer(ADMIN, second, SECOND_LECTURER.userId());
        fails(ACCESS_DENIED, () -> f.courseService.revokeInvitation(LECTURER, second));
        check(f.courseService.get(SECOND_LECTURER, second).lecturerId().equals(SECOND_LECTURER.userId()),
                "Reassignment must transfer current authority");
    }

    private static void assignmentLifecycle(ApplicationMySqlFixture f) {
        var course = f.openCourse();
        var invitation = f.invite(course);
        f.membership.joinCourse(STUDENT, invitation);
        f.membership.joinCourse(SECOND_STUDENT, invitation);
        f.accounts.disable(ADMIN, SECOND_STUDENT.userId());
        var assistant = actor(8);
        f.membership.appointTeachingAssistant(LECTURER, course, assistant.userId());
        var own = f.assignmentService.createDraft(assistant, course, ApplicationMySqlFixture.DRAFT).getId();
        var lecturer = f.draft(course);
        f.assignmentService.updateDraft(assistant, own, ApplicationMySqlFixture.DRAFT);
        fails(ACCESS_DENIED, () -> f.assignmentService.deleteDraft(assistant, lecturer));
        fails(ACCESS_DENIED, () -> f.assignmentService.publish(assistant, own));
        f.membership.revokeTeachingAssistant(LECTURER, course, assistant.userId());
        fails(ACCESS_DENIED, () -> f.assignmentService.updateDraft(assistant, own, ApplicationMySqlFixture.DRAFT));
        f.assignmentService.deleteDraft(LECTURER, lecturer);
        check(f.assignments.findById(lecturer).isEmpty(), "Draft deletion must remove the row");

        AtomicInteger inserts = new AtomicInteger();
        var failing = before(AssignmentProgressRepository.class, f.progress, "insert", args -> true, () -> {
            if (inserts.incrementAndGet() == 2) {
                throw new ApplicationException(PERSISTENCE_FAILURE, "Synthetic progress insertion failure");
            }
        });
        var publisher = f.assignments(f.users, f.courses, f.assignments, f.enrollments,
                new AssignmentProgressInitializer(f.assignments, failing));
        fails(PERSISTENCE_FAILURE, () -> publisher.publish(LECTURER, own));
        check(f.assignments.findById(own).orElseThrow().getStatus() == DRAFT
                        && f.progress.findByAssignmentId(own).isEmpty(),
                "A mid-publication failure must roll back both status and partial progress");
        f.assignmentService.publish(LECTURER, own);
        check(f.progress.findByAssignmentId(own).size() == 2
                        && f.progressFor(own, SECOND_STUDENT).getStatus() == NOT_STARTED,
                "Publication includes disabled students whose enrollment remains active");
        check(f.analytics.assignmentProgress(LECTURER, own).activeEnrollmentCount() == 2,
                "Teaching statistics count active enrollments even if the account is disabled");
        f.accounts.enable(ADMIN, SECOND_STUDENT.userId());

        var revised = new AssignmentService.Requirements("Revised work", null, NOW.plusSeconds(1),
                ImportanceLevel.HIGH);
        check(f.assignmentService.revisePublished(LECTURER, own, revised).getCreatorId().equals(assistant.userId()),
                "Revision must preserve the original creator");
        expect(DomainException.class, () -> f.assignmentService.revisePublished(LECTURER, own,
                ApplicationMySqlFixture.DRAFT));
        expect(DomainException.class, () -> f.assignmentService.deleteDraft(LECTURER, own));
        f.assignmentService.cancel(LECTURER, own);
        check(f.assignmentService.get(STUDENT, own).getStatus() == CANCELLED
                        && f.progress.findByAssignmentId(own).size() == 2,
                "Cancellation must preserve student history and progress");
        expect(DomainException.class, () -> f.assignmentService.publish(LECTURER, own));
        fails(CONFLICT, () -> f.progressService.complete(STUDENT, f.progressFor(own, STUDENT).getId()));
    }

    private static void learningFeedbackAndAnalytics(ApplicationMySqlFixture f) {
        var course = f.openCourse();
        var progress = f.enrollAndPublish(course);
        var assignment = f.progress.findById(progress).orElseThrow().getAssignmentId();
        var assistant = actor(8);
        f.membership.appointTeachingAssistant(LECTURER, course, assistant.userId());
        check(f.progressService.getOwn(STUDENT, progress).progress().getStatus() == NOT_STARTED,
                "Student progress starts at NOT_STARTED");
        fails(ACCESS_DENIED, () -> f.progressService.updateNotes(SECOND_STUDENT, progress, "Illegal"));
        f.progressService.markInProgress(STUDENT, progress);
        f.progressService.updateNotes(STUDENT, progress, "Private academic note");
        f.progressService.reportBlocker(STUDENT, progress, "Reported obstacle");
        var teaching = f.progressService.inspectForTeaching(assistant, progress);
        check(teaching.status() == BLOCKED && teaching.blockerReason().orElseThrow().equals("Reported obstacle")
                        && !teaching.toString().contains("Private academic note"), "Teacher projection must omit notes");
        check(f.progressService.complete(STUDENT, progress).overdue()
                        && f.progressService.complete(STUDENT, progress).progress().getCompletedAt().orElseThrow().equals(NOW),
                "Completion after the deadline is permitted and idempotent");
        var reopened = f.progressService.markInProgress(STUDENT, progress).progress();
        check(reopened.getStatus() == IN_PROGRESS && reopened.getCompletedAt().isEmpty()
                        && reopened.getBlockerReason().isEmpty(), "Reopening clears completion and blocker state");
        check(f.progressService.reportBlocker(STUDENT, progress, null).progress().getBlockerReason().isEmpty(),
                "A blocker reason is optional");

        var assistantFeedback = f.feedbackService.create(assistant, progress, "Assistant feedback");
        var lecturerFeedback = f.feedbackService.create(LECTURER, progress, "Lecturer feedback");
        f.feedbackService.revise(assistant, assistantFeedback.getId(), "Revised assistant feedback");
        f.accounts.disable(ADMIN, assistant.userId());
        fails(ACCOUNT_DISABLED, () -> f.feedbackService.revise(assistant, assistantFeedback.getId(), "Disabled edit"));
        check(f.assistants.existsByCourseIdAndAssistantId(course, assistant.userId())
                        && f.feedback.findById(assistantFeedback.getId()).isPresent(),
                "Disabling an assistant preserves their appointment and authored feedback");
        f.accounts.enable(ADMIN, assistant.userId());
        fails(ACCESS_DENIED, () -> f.feedbackService.delete(LECTURER, assistantFeedback.getId()));
        f.feedbackService.delete(LECTURER, lecturerFeedback.getId());
        fails(ACCESS_DENIED, () -> f.stepService.list(ADMIN, progress));
        fails(ACCESS_DENIED, () -> f.stepService.list(assistant, progress));

        AtomicInteger invocations = new AtomicInteger();
        var planning = f.planning((title, description) -> {
            f.transactions.requireNoTransaction();
            check(title.equals(ApplicationMySqlFixture.DRAFT.title()) && description.equals(ApplicationMySqlFixture.DRAFT.description()),
                    "Planner receives only assignment content");
            invocations.incrementAndGet();
            return List.of(new LearningStepSuggestion("Read the brief", null),
                    new LearningStepSuggestion("Create an outline", "Use headings"));
        });
        fails(ACCESS_DENIED, () -> planning.suggest(LECTURER, assignment));
        expect(IllegalStateException.class, () -> f.transactions.inTransaction(() -> planning.suggest(STUDENT, assignment)));
        var suggestions = planning.suggest(STUDENT, assignment);
        check(invocations.get() == 1 && f.stepService.list(STUDENT, progress).isEmpty(),
                "Planning must authorize first and return without persisting");
        fails(EXTERNAL_SERVICE_FAILURE, () -> f.planning((title, description) -> {
            throw new ApplicationException(EXTERNAL_SERVICE_FAILURE, "Synthetic planner outage");
        }).suggest(STUDENT, assignment));

        var manual = f.stepService.create(STUDENT, progress, new LearningStepService.Details("Manual task", null),
                null, null);
        f.stepService.revise(STUDENT, manual.getId(), new LearningStepService.Details("Revised task", "Details"));
        f.stepService.reschedule(STUDENT, manual.getId(), NOW, NOW.plusSeconds(1));
        expect(DomainException.class, () -> f.stepService.reschedule(STUDENT, manual.getId(), NOW, NOW.plusNanos(1)));
        f.stepService.updateNotes(STUDENT, manual.getId(), "Private step note");
        f.stepService.markInProgress(STUDENT, manual.getId());
        f.stepService.markBlocked(STUDENT, manual.getId());
        f.stepService.complete(STUDENT, manual.getId());
        f.stepService.delete(STUDENT, manual.getId());

        AtomicInteger stepInserts = new AtomicInteger();
        var failing = before(LearningStepRepository.class, f.steps, "insert", args -> true, () -> {
            if (stepInserts.incrementAndGet() == 2) {
                throw new ApplicationException(PERSISTENCE_FAILURE, "Synthetic step insertion failure");
            }
        });
        fails(PERSISTENCE_FAILURE, () -> f.steps(failing).acceptSuggestions(STUDENT, progress, suggestions));
        check(f.stepService.list(STUDENT, progress).isEmpty(), "Selected steps must roll back as a group");
        var accepted = f.stepService.acceptSuggestions(STUDENT, progress, suggestions);
        check(accepted.size() == 2 && accepted.stream().allMatch(s -> s.getStatus() == NOT_STARTED
                        && s.getPlannedStart().isEmpty() && s.getPlannedEnd().isEmpty()),
                "Selected steps use ordinary creation defaults");
        f.stepService.delete(STUDENT, accepted.getFirst().getId());
        check(f.progressService.getOwn(STUDENT, progress).progress().getStatus() == BLOCKED,
                "Feedback and private steps must leave formal progress unchanged");

        check(f.analytics.studentAssignments(STUDENT).stream().anyMatch(result -> result.assignmentId().equals(assignment))
                        && f.analytics.studentCourseProgress(STUDENT).stream().anyMatch(row -> row.courseId().equals(course))
                        && f.analytics.assignmentProgress(assistant, assignment).blockedCount() == 1
                        && f.analytics.lecturerCourses(LECTURER).courseCount() > 0
                        && f.analytics.administration(ADMIN).activeEnrollmentCount() > 0,
                "All four query ports must return authorized formal statistics");
        fails(ACCESS_DENIED, () -> f.analytics.administration(STUDENT));
        fails(ACCESS_DENIED, () -> f.analytics.assignmentProgress(STUDENT, assignment));
        f.membership.revokeTeachingAssistant(LECTURER, course, assistant.userId());
        fails(ACCESS_DENIED, () -> f.feedbackService.revise(assistant, assistantFeedback.getId(), "Revoked"));
        fails(ACCESS_DENIED, () -> f.analytics.assignmentProgress(assistant, assignment));
        f.membership.removeStudent(LECTURER, course, STUDENT.userId());
        fails(NOT_ENROLLED, () -> f.stepService.acceptSuggestions(STUDENT, progress, suggestions));
        fails(NOT_ENROLLED, () -> f.feedbackService.create(LECTURER, progress, "Inactive target"));
        f.assignmentService.cancel(LECTURER, assignment);
        f.courseService.archive(LECTURER, course);
        check(f.feedbackService.listForStudent(STUDENT, progress).getFirst().getId().equals(assistantFeedback.getId())
                        && f.stepService.list(STUDENT, progress).size() == 1
                        && f.progressService.getOwn(STUDENT, progress).progress().getNotes().isPresent(),
                "Removal, cancellation, archive and assistant revocation must retain the owner's history");
        check(f.analytics.studentAssignments(STUDENT).stream().noneMatch(result -> result.assignmentId().equals(assignment)),
                "Cancelled or inactive records are absent from current student statistics");
    }
}

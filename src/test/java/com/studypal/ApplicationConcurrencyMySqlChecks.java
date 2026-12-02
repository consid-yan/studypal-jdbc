package com.studypal;

import com.studypal.application.account.port.StudentRepository;
import com.studypal.application.account.port.UserAccountRepository;
import com.studypal.application.assignment.port.AssignmentProgressRepository;
import com.studypal.application.assignment.port.AssignmentRepository;
import com.studypal.application.assignment.port.LearningStepSuggestion;
import com.studypal.application.course.port.CourseRepository;
import com.studypal.application.course.port.EnrollmentRepository;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.domain.model.user.account.AccountStatus;

import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static com.studypal.ApplicationMySqlFixture.*;
import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.application.error.ApplicationErrorCode.*;

final class ApplicationConcurrencyMySqlChecks {
    private final ApplicationMySqlFixture f;

    ApplicationConcurrencyMySqlChecks(ApplicationMySqlFixture fixture) {
        this.f = fixture;
    }

    void run() {
        publicationVersusJoining(false);
        publicationVersusWithdrawal();
        publicationVersusJoining(true);
        duplicateEnrollment();
        enrollmentVersusAppointment();
        enrollmentVersusInvitationReplacement();
        disableLecturerVersusCourseCreation();
        disableLecturerVersusReassignment();
        reciprocalAdministratorDisablement();
        disableStudentVersusProgress();
        archivingVersusDraftRevision();
        archivingVersusProgress();
        cancellingVersusProgress();
        twoProgressMutations();
        revokeAssistantVersusDraft();
        revokeAssistantVersusFeedback();
        reassignLecturerVersusFeedback();
        acceptingSuggestionsAfterRemoval();
        removeMajorVersusStudentCreation();
        System.out.println("Passed all 19 StudyPal application concurrency scenarios on MySQL.");
        administratorSetChangesDuringDiscovery();
        System.out.println("Passed administrator rediscovery after concurrent re-enablement.");
    }

    private void publicationVersusJoining(boolean reinstate) {
        var course = f.openCourse();
        var code = f.invite(course);
        if (reinstate) {
            f.membership.joinCourse(STUDENT, code);
            f.membership.removeStudent(LECTURER, course, STUDENT.userId());
        }
        var assignment = f.draft(course);
        var gate = new Gate();
        var scans = new AtomicInteger();
        var discovered = after(EnrollmentRepository.class, f.enrollments, "findActiveByCourseId",
                args -> args[0].equals(course), () -> {
                    scans.incrementAndGet();
                    gate.pauseOnce();
                });
        var publisher = f.assignments(f.users, f.courses, f.assignments, discovered, f.initializer);
        race(gate, () -> publisher.publish(LECTURER, assignment), null, () -> {
            if (reinstate) {
                f.membership.reinstateStudent(ADMIN, course, STUDENT.userId());
            } else {
                f.membership.joinCourse(STUDENT, code);
            }
        });
        check(scans.get() == 4 && f.progress.findByAssignmentId(assignment).size() == 1
                        && f.progressFor(assignment, STUDENT).getStatus() == ProgressStatus.NOT_STARTED,
                "Publication must rediscover a new active roster member and initialize progress exactly once");
    }

    private void publicationVersusWithdrawal() {
        var course = f.openCourse();
        f.membership.joinCourse(STUDENT, f.invite(course));
        var assignment = f.draft(course);
        var lock = courseRace(course);
        var publisher = f.assignments(f.users, lock.first(), f.assignments, f.enrollments, f.initializer);
        var withdrawing = f.membership(f.users, lock.second());
        race(lock.gate(), () -> publisher.publish(LECTURER, assignment), lock.contender(),
                () -> withdrawing.withdrawFromCourse(STUDENT, course));
        check(f.membership.ownEnrollment(STUDENT, course).orElseThrow().status() == EnrollmentStatus.WITHDRAWN
                        && f.progress.findByAssignmentId(assignment).size() == 1,
                "Withdrawal must preserve progress created by earlier publication");
    }

    private void duplicateEnrollment() {
        var course = f.openCourse();
        var code = f.invite(course);
        var assignment = f.publish(course);
        var lock = courseRace(course);
        race(lock.gate(), () -> f.membership(f.users, lock.first()).joinCourse(STUDENT, code), lock.contender(),
                () -> fails(ALREADY_ENROLLED, () -> f.membership(f.users, lock.second()).joinCourse(STUDENT, code)));
        check(f.enrollments.findActiveByCourseId(course).size() == 1
                        && f.progress.findByAssignmentId(assignment).size() == 1,
                "Duplicate enrollment must leave one enrollment and one progress record");
    }

    private void enrollmentVersusAppointment() {
        var course = f.openCourse();
        var code = f.invite(course);
        var lock = courseRace(course);
        race(lock.gate(), () -> f.membership(f.users, lock.first()).joinCourse(STUDENT, code), lock.contender(),
                () -> fails(CONFLICT, () -> f.membership(f.users, lock.second())
                        .appointTeachingAssistant(LECTURER, course, STUDENT.userId())));
        check(f.enrollments.existsActiveByCourseIdAndStudentId(course, STUDENT.userId())
                        && !f.assistants.existsByCourseIdAndAssistantId(course, STUDENT.userId()),
                "Enrollment and teaching appointment must stay mutually exclusive");
    }

    private void enrollmentVersusInvitationReplacement() {
        var course = f.openCourse();
        var previous = f.invite(course);
        var lock = courseRace(course);
        race(lock.gate(), () -> f.courses(f.users, lock.first(), new SecureRandom())
                        .replaceInvitation(LECTURER, course, null), lock.contender(),
                () -> fails(RESOURCE_NOT_FOUND, () -> f.membership(f.users, lock.second()).joinCourse(STUDENT, previous)));
        check(!f.courses.findById(course).orElseThrow().getInvitationCode().orElseThrow().equals(previous)
                        && f.enrollments.findByCourseIdAndStudentId(course, STUDENT.userId()).isEmpty(),
                "Enrollment must recheck the locked course's replacement invitation");
    }

    private void disableLecturerVersusCourseCreation() {
        var lecturer = f.createLecturer("disable-create", 900011);
        var lock = accountRace(lecturer.userId());
        race(lock.gate(), () -> f.accounts(lock.first(), f.students, f.courses, f.passwords)
                        .disable(ADMIN, lecturer.userId()), lock.contender(),
                () -> fails(ACCOUNT_DISABLED, () -> f.courses(lock.second(), f.courses, new SecureRandom())
                        .create(ADMIN, lecturer.userId(), CODE, COURSE_DETAILS)));
        check(f.users.findById(lecturer.userId()).orElseThrow().getStatus() == AccountStatus.DISABLED
                        && f.courses.findActiveByLecturerId(lecturer.userId()).isEmpty(),
                "A disabled lecturer cannot become responsible for a new course");
    }

    private void disableLecturerVersusReassignment() {
        var lecturer = f.createLecturer("disable-reassign", 900012);
        var course = f.openCourse();
        var lock = accountRace(lecturer.userId());
        race(lock.gate(), () -> f.accounts(lock.first(), f.students, f.courses, f.passwords)
                        .disable(ADMIN, lecturer.userId()), lock.contender(),
                () -> fails(ACCOUNT_DISABLED, () -> f.courses(lock.second(), f.courses, new SecureRandom())
                        .reassignLecturer(ADMIN, course, lecturer.userId())));
        check(f.users.findById(lecturer.userId()).orElseThrow().getStatus() == AccountStatus.DISABLED
                        && f.courses.findById(course).orElseThrow().getLecturerId().equals(LECTURER.userId()),
                "Reassignment must preserve the active responsible lecturer when the replacement becomes disabled");
    }

    private void reciprocalAdministratorDisablement() {
        var other = f.createAdmin("reciprocal", 900013);
        var lock = accountRace(ADMIN.userId());
        race(lock.gate(), () -> f.accounts(lock.first(), f.students, f.courses, f.passwords)
                        .disable(ADMIN, other.userId()), lock.contender(),
                () -> fails(ACCOUNT_DISABLED, () -> f.accounts(lock.second(), f.students, f.courses, f.passwords)
                        .disable(other, ADMIN.userId())));
        check(f.users.findActiveAdministratorIds().equals(List.of(ADMIN.userId()))
                        && f.admins.findById(other.userId()).isPresent(),
                "Reciprocal disablement must leave one active administrator and preserve both profiles");
        fails(ACCESS_DENIED, () -> f.accounts.disable(ADMIN, ADMIN.userId()));
    }

    private void administratorSetChangesDuringDiscovery() {
        var target = f.createAdmin("active-admin-target", 900021);
        var newlyActive = f.createAdmin("active-admin-reenabled", 900022);
        f.accounts.disable(ADMIN, newlyActive.userId());
        var gate = new Gate();
        var scans = new AtomicInteger();
        var discovery = after(UserAccountRepository.class, f.users, "findActiveAdministratorIds",
                args -> true, () -> {
                    scans.incrementAndGet();
                    gate.pauseOnce();
                });
        race(gate, () -> f.accounts(discovery, f.students, f.courses, f.passwords).disable(ADMIN, target.userId()),
                null, () -> f.accounts.enable(ADMIN, newlyActive.userId()));
        check(scans.get() == 4 && f.users.findActiveAdministratorIds().equals(List.of(ADMIN.userId(), newlyActive.userId())),
                "Disablement must rebuild its lock plan when an administrator is re-enabled after discovery");
    }

    private void disableStudentVersusProgress() {
        var course = f.openCourse();
        var progress = f.enrollAndPublish(course);
        var lock = accountRace(STUDENT.userId());
        race(lock.gate(), () -> f.accounts(lock.first(), f.students, f.courses, f.passwords)
                        .disable(ADMIN, STUDENT.userId()), lock.contender(),
                () -> fails(ACCOUNT_DISABLED, () -> f.progress(lock.second(), f.courses, f.assignments, f.progress)
                        .complete(STUDENT, progress)));
        check(f.progress.findById(progress).orElseThrow().getStatus() == ProgressStatus.NOT_STARTED
                        && f.enrollments.existsActiveByCourseIdAndStudentId(course, STUDENT.userId()),
                "Disablement must prevent later authenticated writes and preserve active enrollment and progress");
        f.accounts.enable(ADMIN, STUDENT.userId());
    }

    private void archivingVersusDraftRevision() {
        var course = f.openCourse();
        var assignment = f.draft(course);
        var lock = courseRace(course);
        race(lock.gate(), () -> f.courses(f.users, lock.first(), new SecureRandom()).archive(LECTURER, course),
                lock.contender(), () -> fails(COURSE_ARCHIVED,
                        () -> f.assignments(f.users, lock.second(), f.assignments, f.enrollments, f.initializer)
                                .updateDraft(LECTURER, assignment, DRAFT)));
        check(f.courses.findById(course).orElseThrow().getStatus() == CourseStatus.ARCHIVED
                        && f.assignments.findById(assignment).orElseThrow().getStatus() == AssignmentStatus.DRAFT,
                "A draft remains present and read-only after a competing archive");
    }

    private void archivingVersusProgress() {
        var course = f.openCourse();
        var progress = f.enrollAndPublish(course);
        var lock = courseRace(course);
        race(lock.gate(), () -> f.courses(f.users, lock.first(), new SecureRandom()).archive(LECTURER, course),
                lock.contender(), () -> fails(COURSE_ARCHIVED,
                        () -> f.progress(f.users, lock.second(), f.assignments, f.progress).complete(STUDENT, progress)));
        check(f.courses.findById(course).orElseThrow().getStatus() == CourseStatus.ARCHIVED
                        && f.progress.findById(progress).orElseThrow().getStatus() == ProgressStatus.NOT_STARTED,
                "Archiving must block a competing formal progress edit");
    }

    private void cancellingVersusProgress() {
        var course = f.openCourse();
        var progress = f.enrollAndPublish(course);
        var assignment = f.progress.findById(progress).orElseThrow().getAssignmentId();
        var lock = lockingRace(AssignmentRepository.class, f.assignments, assignment);
        var services = f.assignments(f.users, f.courses, lock.first(), f.enrollments, f.initializer);
        race(lock.gate(), () -> services.cancel(LECTURER, assignment), lock.contender(),
                () -> fails(CONFLICT,
                        () -> f.progress(f.users, f.courses, lock.second(), f.progress).complete(STUDENT, progress)));
        check(f.assignments.findById(assignment).orElseThrow().getStatus() == AssignmentStatus.CANCELLED
                        && f.progress.findById(progress).orElseThrow().getStatus() == ProgressStatus.NOT_STARTED,
                "Cancellation must preserve progress and prevent a competing update");
    }

    private void twoProgressMutations() {
        var course = f.openCourse();
        var progress = f.enrollAndPublish(course);
        var lock = lockingRace(AssignmentProgressRepository.class, f.progress, progress);
        race(lock.gate(), () -> f.progress(f.users, f.courses, f.assignments, lock.first())
                        .updateNotes(STUDENT, progress, "Concurrent private notes"), lock.contender(),
                () -> f.progress(f.users, f.courses, f.assignments, lock.second()).complete(STUDENT, progress));
        var stored = f.progress.findById(progress).orElseThrow();
        check(stored.getStatus() == ProgressStatus.COMPLETED
                        && stored.getNotes().orElseThrow().equals("Concurrent private notes"),
                "Serialized progress edits must preserve disjoint updates");
    }

    private void revokeAssistantVersusDraft() {
        var course = f.openCourse();
        var assistant = actor(8);
        f.membership.appointTeachingAssistant(LECTURER, course, assistant.userId());
        var draft = f.assignmentService.createDraft(assistant, course, DRAFT).getId();
        var lock = courseRace(course);
        race(lock.gate(), () -> f.membership(f.users, lock.first())
                        .revokeTeachingAssistant(LECTURER, course, assistant.userId()), lock.contender(),
                () -> fails(ACCESS_DENIED,
                        () -> f.assignments(f.users, lock.second(), f.assignments, f.enrollments, f.initializer)
                                .deleteDraft(assistant, draft)));
        check(!f.assistants.existsByCourseIdAndAssistantId(course, assistant.userId())
                        && f.assignments.findById(draft).orElseThrow().getCreatorId().equals(assistant.userId()),
                "Revocation must keep the assistant's draft and remove their editing authority");
    }

    private void revokeAssistantVersusFeedback() {
        var course = f.openCourse();
        var progress = f.enrollAndPublish(course);
        var assistant = actor(8);
        f.membership.appointTeachingAssistant(LECTURER, course, assistant.userId());
        var feedback = f.feedbackService.create(assistant, progress, "Original assistant feedback").getId();
        var lock = courseRace(course);
        race(lock.gate(), () -> f.membership(f.users, lock.first())
                        .revokeTeachingAssistant(LECTURER, course, assistant.userId()), lock.contender(),
                () -> fails(ACCESS_DENIED,
                        () -> f.feedback(f.users, lock.second(), f.assignments).revise(assistant, feedback, "Late edit")));
        check(!f.assistants.existsByCourseIdAndAssistantId(course, assistant.userId())
                        && f.feedback.findById(feedback).orElseThrow().getContent().equals("Original assistant feedback"),
                "Revocation must preserve feedback content and remove editing authority");
    }

    private void reassignLecturerVersusFeedback() {
        var course = f.openCourse();
        var progress = f.enrollAndPublish(course);
        var feedback = f.feedbackService.create(LECTURER, progress, "Original lecturer feedback").getId();
        var lock = courseRace(course);
        race(lock.gate(), () -> f.courses(f.users, lock.first(), new SecureRandom())
                        .reassignLecturer(ADMIN, course, SECOND_LECTURER.userId()), lock.contender(),
                () -> fails(ACCESS_DENIED,
                        () -> f.feedback(f.users, lock.second(), f.assignments).revise(LECTURER, feedback, "Late edit")));
        fails(ACCESS_DENIED, () -> f.feedbackService.delete(SECOND_LECTURER, feedback));
        check(f.courses.findById(course).orElseThrow().getLecturerId().equals(SECOND_LECTURER.userId())
                        && f.feedback.findById(feedback).orElseThrow().getAuthorId().equals(LECTURER.userId()),
                "Reassignment must transfer authority while preserving historical authorship");
    }

    private void acceptingSuggestionsAfterRemoval() {
        var course = f.openCourse();
        var progress = f.enrollAndPublish(course);
        var assignment = f.progress.findById(progress).orElseThrow().getAssignmentId();
        var gate = new Gate();
        var planner = f.planning((title, description) -> {
            f.transactions.requireNoTransaction();
            gate.pauseOnce();
            return List.of(new LearningStepSuggestion("Review the requirements", null));
        });
        race(gate, () -> {
            var suggestions = planner.suggest(STUDENT, assignment);
            fails(NOT_ENROLLED, () -> f.stepService.acceptSuggestions(STUDENT, progress, suggestions));
        }, null, () -> f.membership.removeStudent(LECTURER, course, STUDENT.userId()));
        check(f.steps.findByAssignmentProgressId(progress).isEmpty()
                        && f.enrollments.findByCourseIdAndStudentId(course, STUDENT.userId()).orElseThrow().status()
                            == EnrollmentStatus.REMOVED,
                "Removal during the external response must prevent later acceptance");
    }

    private void removeMajorVersusStudentCreation() {
        var major = f.majorService.create(ADMIN, "Concurrent major").id();
        var gate = new Gate();
        var students = before(StudentRepository.class, f.students, "insert", args -> true, gate::pauseOnce);
        var accounts = f.accounts(f.users, students, f.courses, f.passwords);
        race(gate, () -> fails(CONFLICT, () -> accounts.createStudent(ADMIN, username("major-race"),
                        details("major-race"), PASSWORD, student(900014, major))),
                null, () -> f.majorService.remove(ADMIN, major));
        check(f.majors.findById(major).isEmpty() && f.users.findByUsername(username("major-race")).isEmpty(),
                "A major deleted after validation must cause creation to roll back the entire account");
    }

    private LockRace<CourseRepository> courseRace(CourseId id) {
        return lockingRace(CourseRepository.class, f.courses, id);
    }

    private LockRace<UserAccountRepository> accountRace(UserId id) {
        return lockingRace(UserAccountRepository.class, f.users, id);
    }

    private static <T> LockRace<T> lockingRace(Class<T> type, T port, Object id) {
        var gate = new Gate();
        var contender = new CountDownLatch(1);
        return new LockRace<>(gate, contender,
                after(type, port, "lockById", args -> args[0].equals(id), gate::pauseOnce),
                before(type, port, "lockById", args -> args[0].equals(id), contender::countDown));
    }

    private record LockRace<T>(Gate gate, CountDownLatch contender, T first, T second) { }
}

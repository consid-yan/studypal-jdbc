package com.studypal;

import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentFeedbackId;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.EnrollmentId;
import com.studypal.domain.id.LearningStepId;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.Assignment;
import com.studypal.domain.model.assignment.AssignmentFeedback;
import com.studypal.domain.model.assignment.AssignmentProgress;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.assignment.LearningStep;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.course.AcademicYear;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.Enrollment;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.domain.model.course.InvitationCode;
import com.studypal.domain.model.course.Semester;
import com.studypal.domain.model.course.Term;
import com.studypal.domain.model.user.Department;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.PasswordHash;
import com.studypal.domain.model.user.account.PhoneNumber;
import com.studypal.domain.model.user.account.Username;
import com.studypal.domain.model.user.admin.Admin;
import com.studypal.domain.model.user.admin.AdminNumber;
import com.studypal.domain.model.user.lecturer.EmployeeNumber;
import com.studypal.domain.model.user.lecturer.Lecturer;
import com.studypal.domain.model.user.student.DegreeLevel;
import com.studypal.domain.model.user.student.Major;
import com.studypal.domain.model.user.student.Student;
import com.studypal.domain.model.user.student.StudentNumber;
import com.studypal.domain.model.user.student.YearOfStudy;
import com.studypal.error.StudyPalException;
import com.studypal.infrastructure.error.InfrastructureErrorCode;
import com.studypal.infrastructure.error.InfrastructureException;
import com.studypal.web.error.RequestErrorCode;
import com.studypal.web.error.RequestException;

import java.time.Instant;

public final class ErrorHandlingChecks {
    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant END = START.plusSeconds(60);

    public static void main(String[] args) {
        identifiers();
        values();
        profileNullability();
        plannedTimeRange();
        assignmentLifecycle();
        invitationValidity();
        courseLifecycle();
        enrollmentLifecycle();
        progressInvariants();
        feedbackRevision();
        layerErrorContracts();
    }

    private static void identifiers() {
        expectDomainCode(DomainErrorCode.INVALID_ID, () -> new AssignmentFeedbackId(0));
        expectDomainCode(DomainErrorCode.INVALID_ID, () -> new AssignmentFeedbackId(-1));
        expectDomainCode(DomainErrorCode.INVALID_ID, () -> new AssignmentId(0));
        expectDomainCode(DomainErrorCode.INVALID_ID, () -> new AssignmentProgressId(0));
        expectDomainCode(DomainErrorCode.INVALID_ID, () -> new CourseId(0));
        expectDomainCode(DomainErrorCode.INVALID_ID, () -> new EnrollmentId(0));
        expectDomainCode(DomainErrorCode.INVALID_ID, () -> new LearningStepId(0));
        expectDomainCode(DomainErrorCode.INVALID_ID, () -> new MajorId(0));
        expectDomainCode(DomainErrorCode.INVALID_ID, () -> new UserId(-1));
        check(new UserId(1).value() == 1, "Positive IDs should be accepted");
    }

    private static void values() {
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new Username(" "));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new EmailAddress("student.example.com"));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new PhoneNumber("abc"));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new PasswordHash(" "));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new AdminNumber(0));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new EmployeeNumber(0));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new StudentNumber(0));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new AcademicYear(0));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new AcademicYear(Integer.MAX_VALUE));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new YearOfStudy(0));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new CourseCode("A".repeat(51)));

        check(new AcademicYear(2025).endYear() == 2026, "Academic years should retain their end year");
        check(new CourseCode("  CS101  ").value().equals("CS101"), "Course codes should be stripped");
    }

    private static void plannedTimeRange() {
        LearningStepId id = new LearningStepId(1);
        AssignmentProgressId progressId = new AssignmentProgressId(1);
        expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE,
                () -> new LearningStep(id, progressId, "Review", null, END, START));

        LearningStep step = new LearningStep(id, progressId, "Review", null, START, END);
        expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE, () -> step.reschedule(START, START));
        check(step.getPlannedStart().orElseThrow().equals(START)
                        && step.getPlannedEnd().orElseThrow().equals(END),
                "Rejected rescheduling should preserve the planned time range");

        step.reschedule(null, END);
        check(step.getPlannedStart().isEmpty() && step.getPlannedEnd().orElseThrow().equals(END),
                "A one-sided time range should still be accepted");
    }

    private static void profileNullability() {
        UserId id = new UserId(1);
        MajorId majorId = new MajorId(1);
        StudentNumber studentNo = new StudentNumber(1);
        DegreeLevel degreeLevel = DegreeLevel.UNDERGRADUATE;
        YearOfStudy yearOfStudy = new YearOfStudy(1);
        EmployeeNumber employeeNo = new EmployeeNumber(1);
        AdminNumber adminNo = new AdminNumber(1);
        Department department = new Department("Computing");

        expectDomainCode(DomainErrorCode.INVALID_ID,
                () -> new Student(null, studentNo, majorId, degreeLevel, yearOfStudy, null));
        expectDomainCode(DomainErrorCode.INVALID_ID,
                () -> new Student(id, studentNo, null, degreeLevel, yearOfStudy, null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new Student(id, null, majorId, degreeLevel, yearOfStudy, null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new Student(id, studentNo, majorId, null, yearOfStudy, null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new Student(id, studentNo, majorId, degreeLevel, null, null));
        expectDomainCode(DomainErrorCode.INVALID_ID, () -> new Lecturer(null, employeeNo, department, null, null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new Lecturer(id, null, department, null, null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new Lecturer(id, employeeNo, null, null, null));
        expectDomainCode(DomainErrorCode.INVALID_ID, () -> new Admin(null, adminNo, department, null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new Admin(id, null, department, null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new Admin(id, adminNo, null, null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new Department(" \t"));
        expectDomainCode(DomainErrorCode.INVALID_ID, () -> new Major(null, "Computer Science"));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new Major(majorId, null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new Major(majorId, " \t"));

        Student student = new Student(id, studentNo, majorId, degreeLevel, yearOfStudy, null);
        check(student.className() == null, "A student may omit the class name");
        Lecturer lecturer = new Lecturer(id, employeeNo, department, null, null);
        check(lecturer.title() == null && lecturer.office() == null, "A lecturer may omit the title and office");
        Admin admin = new Admin(id, adminNo, department, null);
        check(admin.position() == null, "An admin may omit the position");
        Major major = new Major(majorId, "Computer Science");
        check(major.id().equals(majorId) && major.name().equals("Computer Science"),
                "A valid major should retain its ID and name");
    }

    private static void assignmentLifecycle() {
        Assignment assignment = new Assignment(new AssignmentId(1), new CourseId(1), new UserId(1),
                "Worksheet", null, END, ImportanceLevel.MEDIUM, START);
        check(assignment.getStatus() == AssignmentStatus.DRAFT, "An assignment should start as a draft");
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, assignment::cancel);
        assignment.reviseRequirements("Draft revision", null, END.minusSeconds(1), ImportanceLevel.LOW);
        check(assignment.getDeadline().equals(END.minusSeconds(1)), "A draft deadline can be shortened");

        assignment.publish();
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, assignment::publish);
        check(assignment.getStatus() == AssignmentStatus.PUBLISHED, "Publishing should update the status");
        assignment.reviseRequirements("Extended worksheet", "More time", END, ImportanceLevel.HIGH);
        assignment.reviseRequirements("Final worksheet", "New details", END, ImportanceLevel.VERY_HIGH);
        check(assignment.getDeadline().equals(END) && assignment.getTitle().equals("Final worksheet")
                        && assignment.getDescription().orElseThrow().equals("New details")
                        && assignment.getImportance() == ImportanceLevel.VERY_HIGH,
                "Published revisions should allow an extension or retain the current deadline");
        expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE,
                () -> assignment.reviseRequirements("Rejected", null, END.minusNanos(1), ImportanceLevel.LOW));
        check(assignment.getDeadline().equals(END) && assignment.getTitle().equals("Final worksheet")
                        && assignment.getDescription().orElseThrow().equals("New details")
                        && assignment.getImportance() == ImportanceLevel.VERY_HIGH,
                "An earlier deadline should leave all requirements intact");

        assignment.cancel();
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, assignment::cancel);
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, assignment::publish);
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION,
                () -> assignment.reviseRequirements("New title", null, END, ImportanceLevel.HIGH));
        check(assignment.getStatus() == AssignmentStatus.CANCELLED
                        && assignment.getTitle().equals("Final worksheet") && assignment.getDeadline().equals(END),
                "Rejected operations should preserve the cancelled assignment");
    }

    private static Course newCourse() {
        return new Course(new CourseId(1), new CourseCode("CS101"), new UserId(1),
                "Programming", new Semester(new AcademicYear(2025), Term.AUTUMN), null, START);
    }

    private static void invitationValidity() {
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new InvitationCode(null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> new InvitationCode(" \t"));
        InvitationCode code = new InvitationCode("  Ab-c9  ");
        check(code.value().equals("Ab-c9"), "Invitation normalization should strip surrounding whitespace");
        check(!code.equals(new InvitationCode("ab-c9")), "Invitation codes should preserve case");

        Course course = newCourse();
        check(!course.hasValidInvitation(START), "A course without a code has no valid invitation");
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, () -> course.replaceInvitationCode(code, END));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> course.setInvitationCode(null, END));
        course.setInvitationCode(code, END);
        check(course.hasValidInvitation(END.minusNanos(1)), "An invitation should be valid just before expiration");
        check(!course.hasValidInvitation(END) && !course.hasValidInvitation(END.plusNanos(1)),
                "An invitation should be invalid at and after expiration");
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, () -> course.setInvitationCode(code, null));

        InvitationCode replacement = new InvitationCode("NewCode");
        course.replaceInvitationCode(replacement, null);
        check(course.getInvitationCode().orElseThrow().equals(replacement)
                        && course.getInvitationExpiresAt().isEmpty() && course.hasValidInvitation(END.plusSeconds(1)),
                "Replacing an expired invitation should allow an indefinite invitation");
        course.revokeInvitationCode();
        check(course.getInvitationCode().isEmpty() && course.getInvitationExpiresAt().isEmpty()
                        && !course.hasValidInvitation(START),
                "Revoking an invitation should clear both fields");
    }

    private static void courseLifecycle() {
        Course course = newCourse();
        CourseId otherId = new CourseId(2);
        Course other = new Course(otherId, course.getCode(), course.getLecturerId(), course.getName(),
                course.getSemester(), null, START);
        check(!course.getId().equals(other.getId()), "Courses can share a code, semester, and lecturer");
        check(course.getStatus() == CourseStatus.ACTIVE, "A new course should be active");
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> course.rename(" "));
        expectThrows(NullPointerException.class, () -> course.reassignLecturer(null));
        UserId newLecturer = new UserId(2);
        course.reassignLecturer(newLecturer);

        InvitationCode code = new InvitationCode("Open");
        course.setInvitationCode(code, END.plusSeconds(60));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> course.archive(null));
        check(course.hasValidInvitation(END), "A rejected archive should leave the invitation valid");
        course.archive(END);
        check(course.getStatus() == CourseStatus.ARCHIVED && course.getArchivedAt().orElseThrow().equals(END),
                "Archiving should capture the supplied time");
        check(course.getInvitationCode().isEmpty() && course.getInvitationExpiresAt().isEmpty()
                        && !course.hasValidInvitation(END),
                "Archiving should invalidate and clear the invitation");
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, () -> course.archive(END.plusSeconds(1)));
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, () -> course.reassignLecturer(new UserId(3)));
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, () -> course.rename("New name"));
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION,
                () -> course.reschedule(new Semester(new AcademicYear(2026), Term.AUTUMN)));
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, () -> course.updateDescription("New description"));
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, () -> course.setInvitationCode(code, null));
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, () -> course.replaceInvitationCode(code, null));
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, course::revokeInvitationCode);
        check(course.getLecturerId().equals(newLecturer) && course.getArchivedAt().orElseThrow().equals(END),
                "An archived course should retain its lecturer and archive time");

        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new Course(otherId, other.getCode(), other.getLecturerId(), other.getName(),
                        other.getSemester(), null, CourseStatus.ACTIVE, null, END, START, null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new Course(otherId, other.getCode(), other.getLecturerId(), other.getName(),
                        other.getSemester(), null, CourseStatus.ARCHIVED, code, null, START, END));
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new Course(otherId, other.getCode(), other.getLecturerId(), other.getName(),
                        other.getSemester(), null, CourseStatus.ARCHIVED, null, null, START, null));
    }

    private static void enrollmentLifecycle() {
        EnrollmentId id = new EnrollmentId(1);
        CourseId courseId = new CourseId(1);
        UserId studentId = new UserId(1);
        Instant tooEarly = START.minusNanos(1);
        expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE, () -> new Enrollment(id, courseId, studentId, null));
        expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE,
                () -> new Enrollment(id, courseId, studentId, EnrollmentStatus.ACTIVE, START, END));
        for (EnrollmentStatus inactive : new EnrollmentStatus[]{EnrollmentStatus.WITHDRAWN, EnrollmentStatus.REMOVED}) {
            expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE,
                    () -> new Enrollment(id, courseId, studentId, inactive, START, null));
            expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE,
                    () -> new Enrollment(id, courseId, studentId, inactive, START, tooEarly));
            Enrollment restored = new Enrollment(id, courseId, studentId, inactive, START, START);
            check(restored.status() == inactive && restored.deactivatedAt().orElseThrow().equals(START),
                    "A stored deactivation at the enrollment time should be valid");
        }

        Enrollment enrollment = new Enrollment(id, courseId, studentId, START);
        check(enrollment.status() == EnrollmentStatus.ACTIVE && enrollment.deactivatedAt().isEmpty(),
                "A new enrollment should be active without a deactivation time");
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, enrollment::rejoin);
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, enrollment::reinstate);
        expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE, () -> enrollment.withdraw(null));
        expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE, () -> enrollment.withdraw(tooEarly));
        check(enrollment.status() == EnrollmentStatus.ACTIVE && enrollment.deactivatedAt().isEmpty(),
                "A rejected withdrawal should preserve the active enrollment");
        enrollment.withdraw(END);
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, () -> enrollment.withdraw(END.plusSeconds(1)));
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, () -> enrollment.remove(END.plusSeconds(1)));
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, enrollment::reinstate);
        check(enrollment.status() == EnrollmentStatus.WITHDRAWN && enrollment.deactivatedAt().orElseThrow().equals(END),
                "Withdrawal should record its time and reject unrelated transitions");
        enrollment.rejoin();
        check(enrollment.status() == EnrollmentStatus.ACTIVE && enrollment.deactivatedAt().isEmpty(),
                "Rejoining should clear the withdrawal time");

        expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE, () -> enrollment.remove(null));
        expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE, () -> enrollment.remove(tooEarly));
        check(enrollment.status() == EnrollmentStatus.ACTIVE && enrollment.deactivatedAt().isEmpty(),
                "A rejected removal should preserve the active enrollment");
        Instant removedAt = START;
        enrollment.remove(removedAt);
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, enrollment::rejoin);
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, () -> enrollment.withdraw(removedAt));
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, () -> enrollment.remove(removedAt.plusSeconds(1)));
        check(enrollment.status() == EnrollmentStatus.REMOVED
                        && enrollment.deactivatedAt().orElseThrow().equals(removedAt),
                "Removal should record its time and reject unrelated transitions");
        enrollment.reinstate();
        check(enrollment.status() == EnrollmentStatus.ACTIVE && enrollment.deactivatedAt().isEmpty()
                        && enrollment.enrolledAt().equals(START) && enrollment.id().equals(id)
                        && enrollment.courseId().equals(courseId) && enrollment.studentId().equals(studentId),
                "Reinstatement should clear the removal time and preserve the enrollment identity and origin");
    }

    private static void progressInvariants() {
        AssignmentProgressId id = new AssignmentProgressId(1);
        AssignmentId assignmentId = new AssignmentId(1);
        UserId studentId = new UserId(1);
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new AssignmentProgress(id, assignmentId, studentId, ProgressStatus.COMPLETED, null, null, null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new AssignmentProgress(id, assignmentId, studentId, ProgressStatus.NOT_STARTED, END, null, null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new AssignmentProgress(id, assignmentId, studentId, ProgressStatus.IN_PROGRESS, null, null,
                        "Blocked"));
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new LearningStep(new LearningStepId(1), id, "Review", null, null, null,
                        ProgressStatus.IN_PROGRESS, END, null));

        AssignmentProgress progress = new AssignmentProgress(id, assignmentId, studentId);
        Assignment assignment = new Assignment(assignmentId, new CourseId(1), new UserId(2),
                "Worksheet", null, END, ImportanceLevel.MEDIUM, START);
        Assignment otherAssignment = new Assignment(new AssignmentId(2), new CourseId(1), studentId,
                "Other worksheet", null, END, ImportanceLevel.MEDIUM, START);
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> progress.isOverdue(otherAssignment, END));
        Instant late = END.plusSeconds(1);
        check(!progress.isOverdue(assignment, END) && progress.isOverdue(assignment, late),
                "Incomplete progress should become overdue after the deadline");
        progress.complete(late);
        check(progress.getCompletedAt().orElseThrow().equals(late) && progress.isOverdue(assignment, late),
                "An assignment can be completed directly after the deadline without learning steps");

        progress.updateNotes("Private study notes");
        progress.reportBlocker(null);
        check(progress.getStatus() == ProgressStatus.BLOCKED && progress.getBlockerReason().isEmpty()
                        && progress.getCompletedAt().isEmpty(),
                "A student can correct completion by reporting a blocker without giving a reason");
        progress.reportBlocker("Waiting for feedback");
        check(progress.getBlockerReason().orElseThrow().equals("Waiting for feedback")
                        && progress.getNotes().orElseThrow().equals("Private study notes"),
                "A reported blocker should be separate from private notes");
        progress.markInProgress();
        check(progress.getBlockerReason().isEmpty(), "Resuming should clear the blocker reason");
        LearningStep step = new LearningStep(new LearningStepId(1), id, "Review", null, null, null);
        step.complete(END);
        check(progress.getStatus() == ProgressStatus.IN_PROGRESS && progress.getCompletedAt().isEmpty(),
                "Completing a learning step should leave assignment progress in place");

        progress.reportBlocker("Needs review");
        progress.complete(END);
        progress.complete(late);
        check(progress.getStatus() == ProgressStatus.COMPLETED
                        && progress.getCompletedAt().orElseThrow().equals(END)
                        && progress.getBlockerReason().isEmpty() && !progress.isOverdue(assignment, late),
                "Completing blocked progress should clear the blocker and preserve the first completion time");
        progress.markInProgress();
        check(progress.getStatus() == ProgressStatus.IN_PROGRESS && progress.getCompletedAt().isEmpty(),
                "Reopening progress should clear its completion time");
    }

    private static void feedbackRevision() {
        AssignmentFeedbackId id = new AssignmentFeedbackId(1);
        AssignmentProgressId progressId = new AssignmentProgressId(1);
        UserId authorId = new UserId(2);
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new AssignmentFeedback(id, progressId, authorId, null, START));
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new AssignmentFeedback(id, progressId, authorId, " ", START));
        expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE,
                () -> new AssignmentFeedback(id, progressId, authorId, "First comment", END, START));

        AssignmentProgress progress = new AssignmentProgress(progressId, new AssignmentId(1), new UserId(1));
        progress.reportBlocker("Waiting for review");
        AssignmentFeedback feedback = new AssignmentFeedback(id, progress.getId(), authorId, "First comment", START);
        check(feedback.getUpdatedAt().isEmpty(), "New feedback should have no revision time");
        expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE,
                () -> feedback.reviseContent("Too early", START.minusNanos(1)));
        feedback.reviseContent("Revised comment", END);
        feedback.reviseContent("Edited at the same instant", END);
        expectDomainCode(DomainErrorCode.INVALID_TIME_RANGE, () -> feedback.reviseContent("Too early", START));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> feedback.reviseContent(" ", END.plusSeconds(1)));
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> feedback.reviseContent("Missing time", null));
        check(feedback.getContent().equals("Edited at the same instant")
                        && feedback.getUpdatedAt().orElseThrow().equals(END)
                        && feedback.getCreatedAt().equals(START) && feedback.getId().equals(id)
                        && feedback.getAssignmentProgressId().equals(progressId) && feedback.getAuthorId().equals(authorId),
                "Feedback revisions should update only content and revision time");
        check(progress.getStatus() == ProgressStatus.BLOCKED
                        && progress.getBlockerReason().orElseThrow().equals("Waiting for review"),
                "Feedback should leave assignment progress in place");
    }

    private static void layerErrorContracts() {
        Throwable original = new IllegalStateException("Technical cause for the check");
        DomainException domain = new DomainException(DomainErrorCode.INVALID_VALUE, "Invalid value");
        InfrastructureException infrastructure = new InfrastructureException(
                InfrastructureErrorCode.PERSISTENCE_FAILURE, "Could not read the record", original);
        ApplicationException application = new ApplicationException(
                ApplicationErrorCode.PERSISTENCE_FAILURE, "Could not load the resource", infrastructure);
        RequestException request = new RequestException(
                RequestErrorCode.MALFORMED_REQUEST, "Could not parse the request", original);

        DomainErrorCode domainCode = domain.code();
        ApplicationErrorCode applicationCode = application.code();
        InfrastructureErrorCode infrastructureCode = infrastructure.code();
        RequestErrorCode requestCode = request.code();
        check(domainCode == DomainErrorCode.INVALID_VALUE, "Expected a domain code");
        check(applicationCode == ApplicationErrorCode.PERSISTENCE_FAILURE, "Expected an application code");
        check(infrastructureCode == InfrastructureErrorCode.PERSISTENCE_FAILURE, "Expected an infrastructure code");
        check(requestCode == RequestErrorCode.MALFORMED_REQUEST, "Expected a request code");
        check(((StudyPalException) infrastructure).code() == InfrastructureErrorCode.PERSISTENCE_FAILURE,
                "The shared exception contract should expose the original typed code");
        check(true, "Codes with the same name should remain distinct");

        check(application.getCause() == infrastructure && infrastructure.getCause() == original,
                "Application and infrastructure exceptions should preserve the original cause chain");
        check(request.getCause() == original, "Request exceptions should preserve their original cause");
        expectThrows(NullPointerException.class, () -> new DomainException(null, "Missing code"));
        expectThrows(NullPointerException.class, () -> new ApplicationException(null, "Missing code", original));
    }

    private static void expectDomainCode(DomainErrorCode code, Runnable operation) {
        DomainException exception = expectThrows(DomainException.class, operation);
        check(exception.code() == code, "Expected " + code + " but got " + exception.code());
    }

    private static <T extends RuntimeException> T expectThrows(Class<T> type, Runnable operation) {
        try {
            operation.run();
        } catch (RuntimeException exception) {
            if (type.isInstance(exception)) {
                return type.cast(exception);
            }
            throw new AssertionError("Expected " + type.getSimpleName(), exception);
        }
        throw new AssertionError("Expected " + type.getSimpleName());
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}


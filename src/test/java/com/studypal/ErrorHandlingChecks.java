package com.studypal;

import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.EnrollmentId;
import com.studypal.domain.id.LearningStepId;
import com.studypal.domain.id.MajorId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.Assignment;
import com.studypal.domain.model.assignment.AssignmentProgress;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.assignment.LearningStep;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.course.AcademicYear;
import com.studypal.domain.model.course.Course;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.Semester;
import com.studypal.domain.model.course.Term;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.domain.model.user.account.PasswordHash;
import com.studypal.domain.model.user.account.PhoneNumber;
import com.studypal.domain.model.user.account.Username;
import com.studypal.domain.model.user.admin.AdminNumber;
import com.studypal.domain.model.user.lecturer.EmployeeNumber;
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
        plannedTimeRange();
        assignmentLifecycle();
        courseLifecycle();
        progressInvariants();
        layerErrorContracts();
        System.out.println("Passed 7 StudyPal error-handling check groups.");
    }

    private static void identifiers() {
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

    private static void assignmentLifecycle() {
        Assignment assignment = new Assignment(new AssignmentId(1), new CourseId(1), new UserId(1),
                "Worksheet", null, END, ImportanceLevel.MEDIUM, START);
        check(assignment.getStatus() == AssignmentStatus.DRAFT, "An assignment should start as a draft");

        assignment.publish();
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, assignment::publish);
        check(assignment.getStatus() == AssignmentStatus.PUBLISHED, "Publishing should update the status");

        assignment.cancel();
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, assignment::cancel);
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, assignment::publish);
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION,
                () -> assignment.reviseRequirements("New title", null, END, ImportanceLevel.HIGH));
        check(assignment.getStatus() == AssignmentStatus.CANCELLED && assignment.getTitle().equals("Worksheet"),
                "Rejected operations should preserve the cancelled assignment");
    }

    private static void courseLifecycle() {
        Course course = new Course(new CourseId(1), new CourseCode("CS101"), new UserId(1),
                "Programming", new Semester(new AcademicYear(2025), Term.AUTUMN), null, START);
        check(course.getStatus() == CourseStatus.ACTIVE, "A new course should be active");
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> course.rename(" "));
        expectThrows(NullPointerException.class, () -> course.reassignLecturer(null));
        course.archive();
        expectDomainCode(DomainErrorCode.INVALID_STATE_TRANSITION, course::archive);
        check(course.getStatus() == CourseStatus.ARCHIVED, "A course should stay archived");
    }

    private static void progressInvariants() {
        AssignmentProgressId id = new AssignmentProgressId(1);
        AssignmentId assignmentId = new AssignmentId(1);
        UserId studentId = new UserId(1);
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new AssignmentProgress(id, assignmentId, studentId, ProgressStatus.COMPLETED, null, null, null));
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new AssignmentProgress(id, assignmentId, studentId, ProgressStatus.IN_PROGRESS, null, null,
                        "Blocked"));
        expectDomainCode(DomainErrorCode.INVALID_VALUE,
                () -> new LearningStep(new LearningStepId(1), id, "Review", null, null, null,
                        ProgressStatus.IN_PROGRESS, END, null));

        AssignmentProgress progress = new AssignmentProgress(id, assignmentId, studentId);
        Assignment otherAssignment = new Assignment(new AssignmentId(2), new CourseId(1), studentId,
                "Other worksheet", null, END, ImportanceLevel.MEDIUM, START);
        expectDomainCode(DomainErrorCode.INVALID_VALUE, () -> progress.isOverdue(otherAssignment, END));
        progress.reportBlocker("Waiting for feedback");
        progress.complete(END);
        progress.complete(END.plusSeconds(1));
        check(progress.getStatus() == ProgressStatus.COMPLETED
                        && progress.getCompletedAt().orElseThrow().equals(END)
                        && progress.getBlockerReason().isEmpty(),
                "Completing blocked progress should clear the blocker and preserve the first completion time");
        progress.markInProgress();
        check(progress.getStatus() == ProgressStatus.IN_PROGRESS && progress.getCompletedAt().isEmpty(),
                "Reopening progress should clear its completion time");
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
        StudyPalException generalFailure = infrastructure;
        check(generalFailure.code() == InfrastructureErrorCode.PERSISTENCE_FAILURE,
                "The shared exception contract should expose the original typed code");
        check(generalFailure.code() != applicationCode, "Codes with the same name should remain distinct");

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


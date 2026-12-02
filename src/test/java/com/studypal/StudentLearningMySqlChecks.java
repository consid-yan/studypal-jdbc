package com.studypal;

import com.studypal.application.analytics.AnalyticsService;
import com.studypal.application.assignment.AssignmentService.Requirements;
import com.studypal.application.assignment.LearningStepService.Details;
import com.studypal.application.assignment.LearningStepService.Plan;
import com.studypal.application.assignment.port.LearningStepSuggestion;
import com.studypal.application.assignment.port.LearningStepRepository;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.course.EnrollmentStatus;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.studypal.ApplicationMySqlFixture.*;
import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.JdbcTransactionChecks.expect;
import static com.studypal.application.error.ApplicationErrorCode.*;

public final class StudentLearningMySqlChecks {
    public static void main(String[] args) {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use a disposable schema with demo fixtures");
        var f = new ApplicationMySqlFixture();
        dashboard(f);
        timing(f);
        privateSteps(f);
        System.out.println("StudentLearningMySqlChecks passed");
    }

    private static void dashboard(ApplicationMySqlFixture f) {
        var initial = f.analytics.studentDashboard(STUDENT);
        check(initial.courses().size() == 1 && initial.courses().getFirst().totalAssignments() == 1
                && initial.courses().getFirst().completedAssignments() == 1 && initial.assignments().size() == 1,
                "Current metrics exclude archived courses, draft and cancelled assignments");
        var assistant = f.analytics.studentDashboard(actor(8));
        check(assistant.courses().getFirst().courseId().equals(new CourseId(2)) && assistant.assignments().size() == 1,
                "Assistant dashboard ignores teaching course and withdrawn enrollment");
        var history = f.analytics.studentLearningRecords(actor(8));
        check(history.size() == 3 && history.stream().filter(row -> !row.record().current()).count() == 2,
                "Own cancelled and withdrawn work appears only in learning records");
        fails(ACCESS_DENIED, () -> f.analytics.studentDashboard(LECTURER));
        fails(ACCESS_DENIED, () -> f.analytics.studentLearningRecords(ADMIN));
        fails(ACCOUNT_DISABLED, () -> f.analytics.studentLearningRecords(DISABLED_STUDENT));
        var empty = f.openCourse();
        f.membership.joinCourse(STUDENT, f.invite(empty));
        var metrics = f.analytics.studentDashboard(STUDENT).courses().stream().filter(row -> row.courseId().equals(empty))
                .findFirst().orElseThrow();
        check(metrics.totalAssignments() == 0 && metrics.completionRate() == 0.0, "A joined empty course remains visible");
    }

    private static void timing(ApplicationMySqlFixture f) {
        var course = new CourseId(1);
        var requirements = new Requirements("Boundary", "Assignment content", NOW, ImportanceLevel.MEDIUM);
        var assignment = f.assignmentService.createDraft(LECTURER, course, requirements).getId();
        fails(RESOURCE_NOT_FOUND, () -> f.progressService.learningRecord(STUDENT, assignment));
        f.assignmentService.publish(LECTURER, assignment);
        var record = f.progressService.learningRecord(STUDENT, assignment);
        var progress = record.progressId();
        check(record.status() == ProgressStatus.NOT_STARTED && !record.overdue(), "Exact deadline remains on time");
        f.progressService.complete(STUDENT, progress);
        f.progressService.complete(STUDENT, progress);
        record = f.progressService.learningRecord(STUDENT, assignment);
        check(record.completedAt().equals(NOW) && !record.overdue(), "Direct and repeated completion retain time");
        f.progressService.reportBlocker(STUDENT, progress, "Question for staff");
        f.progressService.updateNotes(STUDENT, progress, "Owner only");
        record = f.progressService.learningRecord(STUDENT, assignment);
        check(record.completedAt() == null && record.status() == ProgressStatus.BLOCKED && record.notes().equals("Owner only"),
                "Correction clears completion and notes remain independent");
        check(f.progressService.inspectForTeaching(LECTURER, progress).blockerReason().orElseThrow().equals("Question for staff"),
                "Staff projection contains the blocker reason");
        f.progressService.markInProgress(STUDENT, progress);
        check(f.progressService.learningRecord(STUDENT, assignment).blockerReason() == null, "Leaving BLOCKED clears reason");

        var late = f.assignmentService.createDraft(LECTURER, course, DRAFT).getId();
        f.assignmentService.publish(LECTURER, late);
        var lateProgress = f.progressService.learningRecord(STUDENT, late).progressId();
        check(f.progressService.complete(STUDENT, lateProgress).overdue(), "Late work can be completed");
        f.assignmentService.revisePublished(LECTURER, late, requirements);
        check(!f.progressService.learningRecord(STUDENT, late).overdue() && f.analytics.studentDashboard(STUDENT)
                .assignments().stream().filter(row -> row.record().assignment().assignmentId().equals(late))
                .noneMatch(AnalyticsService.StudentAssignment::overdue), "Current deadline extension affects both views");
    }

    private static void privateSteps(ApplicationMySqlFixture f) {
        var course = f.openCourse();
        f.membership.joinCourse(STUDENT, f.invite(course));
        var assignment = f.assignmentService.createDraft(LECTURER, course, DRAFT).getId();
        f.assignmentService.publish(LECTURER, assignment);
        var parent = f.progressService.learningRecord(STUDENT, assignment).progressId();
        var step = f.stepService.create(STUDENT, parent, new Plan(new Details("Plan", null), null, NOW, "Keep"));
        expect(DomainException.class, () -> f.stepService.revise(STUDENT, parent, step.getId(),
                new Plan(new Details("Invalid edit", null), NOW, NOW, "Discard")));
        check(f.stepService.list(STUDENT, parent).getFirst().getTitle().equals("Plan"), "Failed edit is atomic");
        var writes = new AtomicInteger();
        var failing = before(LearningStepRepository.class, f.steps, "insert", args -> true, () -> {
            if (writes.incrementAndGet() == 2) {
                throw new ApplicationException(PERSISTENCE_FAILURE, "Synthetic second insert failure");
            }
        });
        fails(PERSISTENCE_FAILURE, () -> f.steps(failing).acceptSuggestions(STUDENT, parent,
                List.of(new LearningStepSuggestion("Temporary", null), new LearningStepSuggestion("Fails", null))));
        check(writes.get() == 2 && f.stepService.list(STUDENT, parent).size() == 1,
                "A failed second insert rolls back the first and preserves the existing step");
        var otherParent = f.progressService.learningRecord(STUDENT, new AssignmentId(1)).progressId();
        fails(RESOURCE_NOT_FOUND, () -> f.stepService.delete(STUDENT, otherParent, step.getId()));
        fails(ACCESS_DENIED, () -> f.stepService.list(LECTURER, parent));
        f.stepService.changeStatus(STUDENT, parent, step.getId(), ProgressStatus.COMPLETED);
        check(f.progressService.learningRecord(STUDENT, assignment).status() == ProgressStatus.NOT_STARTED,
                "A completed private step leaves formal progress unchanged");
        f.membership.removeStudent(LECTURER, course, STUDENT.userId());
        check(f.progressService.learningRecord(STUDENT, assignment).enrollmentStatus() == EnrollmentStatus.REMOVED
                && f.stepService.list(STUDENT, parent).getFirst().getNotes().orElseThrow().equals("Keep"),
                "Private work remains visible after removal");
        fails(NOT_ENROLLED, () -> f.stepService.delete(STUDENT, parent, step.getId()));
        fails(NOT_ENROLLED, () -> f.stepService.acceptSuggestions(STUDENT, parent, List.of(new LearningStepSuggestion("Later", null))));
    }
}

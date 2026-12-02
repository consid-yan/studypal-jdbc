package com.studypal;

import com.studypal.application.assignment.AssignmentService.Requirements;
import com.studypal.application.assignment.query.LecturerAssignmentProgressSummary;
import com.studypal.domain.id.AssignmentFeedbackId;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.course.EnrollmentStatus;

import java.util.List;

import static com.studypal.ApplicationMySqlFixture.*;
import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.application.error.ApplicationErrorCode.*;

public final class TeachingAssignmentMySqlChecks {
    private static final CourseId COURSE = new CourseId(1);
    private static final AssignmentId PUBLISHED = new AssignmentId(1);
    private static final AssignmentId CANCELLED = new AssignmentId(3);

    public static void main(String[] args) {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use a disposable schema with demo fixtures");
        var f = new ApplicationMySqlFixture();
        reports(f);
        feedback(f);
        publication(f);
        System.out.println("TeachingAssignmentMySqlChecks passed");
    }

    private static void reports(ApplicationMySqlFixture f) {
        var lecturer = f.analytics.teachingReport(LECTURER, PUBLISHED);
        check(lecturer.current().activeEnrollmentCount() == 4 && lecturer.current().completedCount() == 1
                && lecturer.current().blockedCount() == 1 && lecturer.current().completionRate() == 0.25,
                "Current statistics use one record per active enrollment");
        check(lecturer.current().students().getFirst().completedAt().orElseThrow().toString()
                .equals("2026-11-13T07:12:36.125Z"), "JDBC preserves completion time in UTC");
        check(lecturer.history().stream().map(LecturerAssignmentProgressSummary.StudentProgress::enrollmentStatus).toList()
                .equals(List.of(EnrollmentStatus.WITHDRAWN, EnrollmentStatus.REMOVED)),
                "Authorized history includes the distinct inactive enrollment states");
        var assistant = f.analytics.teachingReport(actor(8), PUBLISHED);
        check(assistant.current().activeEnrollmentCount() == 4 && assistant.history().isEmpty()
                && assistant.feedbackVisible(), "Assistant sees only the current roster");
        fails(ACCESS_DENIED, () -> f.analytics.teachingReport(STUDENT, PUBLISHED));
        fails(ACCESS_DENIED, () -> f.analytics.teachingReport(SECOND_LECTURER, PUBLISHED));
        var cancelled = f.analytics.teachingReport(LECTURER, CANCELLED);
        check(cancelled.current() == null && cancelled.history().size() == 6 && cancelled.feedbackVisible(),
                "Cancellation retains the earlier roster outside current statistics");
        fails(CONFLICT, () -> f.analytics.teachingReport(actor(8), CANCELLED));
    }

    private static void feedback(ApplicationMySqlFixture f) {
        var service = f.feedbackService;
        var blocked = new AssignmentProgressId(3);
        var other = new AssignmentProgressId(4);
        var entry = service.inspectForTeaching(actor(8), blocked);
        check(entry.writable() && entry.studentName().equals("Sam Lee") && entry.entries().size() == 2
                && entry.entries().getFirst().editable() && !entry.entries().getLast().editable(),
                "Scoped feedback identifies its student and marks only the author's entry editable");
        var assistantItem = new AssignmentFeedbackId(1);
        fails(ACCESS_DENIED, () -> service.delete(LECTURER, blocked, assistantItem));
        fails(RESOURCE_NOT_FOUND, () -> service.revise(actor(8), other, assistantItem, "Wrong parent"));
        fails(RESOURCE_NOT_FOUND, () -> service.delete(actor(8), other, assistantItem));
        var revised = service.revise(actor(8), blocked, assistantItem, "Model the edition first.");
        check(revised.getUpdatedAt().orElseThrow().equals(NOW)
                && revised.getAuthorId().equals(actor(8).userId())
                && revised.getAssignmentProgressId().equals(blocked)
                && revised.getCreatedAt().equals(entry.entries().getFirst().createdAt()),
                "Revision preserves immutable feedback references and creation time");
        for (long history : List.of(5L, 6L, 7L)) {
            var id = new AssignmentProgressId(history);
            check(!service.inspectForTeaching(LECTURER, id).writable(), "Lecturer can read inactive or cancelled history");
            fails(ACCESS_DENIED, () -> service.inspectForTeaching(actor(8), id));
        }
        var archived = service.inspectForTeaching(SECOND_LECTURER, new AssignmentProgressId(14));
        check(!archived.writable() && !archived.entries().getFirst().editable(), "Retained lecturer sees read-only archive");
        fails(ACCESS_DENIED, () -> service.inspectForTeaching(ADMIN, blocked));
        fails(ACCESS_DENIED, () -> service.inspectForTeaching(STUDENT, new AssignmentProgressId(1)));
    }

    private static void publication(ApplicationMySqlFixture f) {
        f.membership.reinstateStudent(LECTURER, COURSE, DISABLED_STUDENT.userId());
        var requirements = new Requirements("Deadline boundary", "Projection check", NOW, ImportanceLevel.VERY_LOW);
        var id = f.assignmentService.createDraft(actor(8), COURSE, requirements).getId();
        check(f.progress.findByAssignmentId(id).isEmpty(), "Draft has no progress");
        f.assignmentService.publish(LECTURER, id);
        f.progressService.complete(STUDENT,
                f.progress.findByAssignmentIdAndStudentId(id, STUDENT.userId()).orElseThrow().getId());
        var report = f.analytics.teachingReport(LECTURER, id);
        var row = report.current().students().getFirst();
        check(report.current().activeEnrollmentCount() == 5 && report.current().students().getLast().studentId()
                .equals(DISABLED_STUDENT.userId()), "Disabled but actively enrolled student remains in scope");
        check(row.status() == ProgressStatus.COMPLETED && !row.overdue(report.deadline(), NOW.plusSeconds(1)),
                "Exact-deadline completion is on time");
        var idAfter = f.assignmentService.revisePublished(LECTURER, id,
                new Requirements("Boundary extended", null, NOW.plusSeconds(60), ImportanceLevel.MEDIUM)).getId();
        check(id.equals(idAfter) && f.progress.findByAssignmentId(id).size() == 5,
                "Published revision preserves assignment and progress identities");
        f.assignmentService.cancel(LECTURER, id);
        check(f.analytics.teachingReport(LECTURER, id).history().size() == 5, "Cancel retains all initialized progress");
        for (var progress : f.progress.findByAssignmentId(id)) {
            check(f.steps.findByAssignmentProgressId(progress.getId()).isEmpty(),
                    "Publication never initializes private steps");
        }
    }
}

package com.studypal.web.controller.assignment;

import com.studypal.application.access.Actor;
import com.studypal.application.analytics.AnalyticsService.StudentAssignment;
import com.studypal.application.assignment.AssignmentProgressService.LearningRecord;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.model.assignment.LearningStep;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.domain.model.user.account.Role;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.StringJoiner;

import static com.studypal.application.error.ApplicationErrorCode.CONFLICT;
import static com.studypal.web.controller.assignment.AssignmentPages.*;

public final class StudentLearningPages {
    static final String LIST = "/learning";
    static final String DETAIL = LIST + "/detail";
    static final String PROGRESS_EDIT = LIST + "/progress";
    static final String NOTES = PROGRESS_EDIT + "/notes";
    static final String STEP_ADD = LIST + "/steps/new";
    static final String STEP_EDIT = LIST + "/steps/edit";
    static final String STEP_STATUS = LIST + "/steps/status";
    static final String STEP_DELETE = LIST + "/steps/delete";
    static final String PLAN_GENERATE = LIST + "/plan/generate";
    static final String PLAN_REVIEW = LIST + "/plan/review";
    static final String PLAN_ACCEPT = LIST + "/plan/accept";
    static final String PLAN_CANCEL = LIST + "/plan/cancel";

    private StudentLearningPages() { }

    public record AssignmentRow(long assignmentId, String title, String course, String due, String importance,
                                ProgressStatus status, String finished, String timing, String historicalState) { }

    public static AssignmentRow row(StudentAssignment assignment) {
        var record = assignment.record();
        var summary = record.assignment();
        return new AssignmentRow(summary.assignmentId().value(), summary.title(), summary.courseName(),
                display(summary.deadline()), label(summary.importance()), summary.status(),
                display(summary.completedAt().orElse(null)), timing(summary.status(), assignment.overdue()),
                record.current() ? null : history(record.assignmentStatus(), record.courseStatus(), record.enrollmentStatus()));
    }

    static void shell(HttpServletRequest request, String heading, String activePage) {
        AssignmentPages.shell(request, Role.STUDENT, false, heading);
        request.setAttribute("activePage", activePage);
        request.setAttribute("learningWorkspace", true);
    }

    static void headers(HttpServletRequest request, LearningRecord detail, String heading) {
        shell(request, heading, "assignmentDetail");
        request.setAttribute("assignmentLinkId", detail.assignmentId().value());
        request.setAttribute("learning", detail);
        request.setAttribute("deadline", display(detail.deadline()));
        request.setAttribute("importance", label(detail.importance()));
        request.setAttribute("completedAt", display(detail.completedAt()));
        request.setAttribute("timing", timing(detail.status(), detail.overdue()));
        if (!detail.writable()) {
            request.setAttribute("history", history(detail.assignmentStatus(), detail.courseStatus(), detail.enrollmentStatus()));
        }
    }

    static void renderDetail(HttpServletRequest request, HttpServletResponse response, Actor actor,
                             ApplicationComponents components, LearningRecord detail) throws ServletException, IOException {
        headers(request, detail, "Assignment Detail");
        var steps = components.learningSteps().list(actor, detail.progressId());
        request.setAttribute("steps", steps.stream().map(StudentLearningPages::step).toList());
        long finished = steps.stream().filter(step -> step.getStatus().isCompleted()).count();
        request.setAttribute("finishedSteps", finished);
        request.setAttribute("stepPercent", percent(finished, steps.size()));
        request.setAttribute("studentFeedback", components.feedback().inspectForStudent(actor, detail.assignmentId()).stream()
                .map(AssignmentPages::displayFeedback).toList());
        WebViews.render(request, response, "learning/detail");
    }

    static void requireEditable(LearningRecord detail) {
        if (!detail.writable()) {
            throw new ApplicationException(CONFLICT, "This is a read-only learning record.");
        }
    }

    static String detail(AssignmentId assignmentId) {
        return DETAIL + "?assignmentId=" + assignmentId.value();
    }

    static String label(Enum<?> value) {
        return value.name().replace('_', ' ');
    }

    private static String timing(ProgressStatus status, boolean overdue) {
        return status.isCompleted() ? (overdue ? "Completed late" : "Completed on time") : overdue ? "Overdue" : null;
    }

    private static String history(AssignmentStatus assignmentStatus, CourseStatus courseStatus,
                                  EnrollmentStatus enrollmentStatus) {
        var states = new StringJoiner(" · ");
        if (assignmentStatus == AssignmentStatus.CANCELLED) {
            states.add("Cancelled assignment");
        }
        if (courseStatus == CourseStatus.ARCHIVED) {
            states.add("Archived course");
        }
        if (enrollmentStatus != EnrollmentStatus.ACTIVE) {
            states.add(enrollmentStatus == null ? "Inactive enrollment" : label(enrollmentStatus));
        }
        return states.toString();
    }

    public static long percent(long completed, long total) {
        return total == 0 ? 0 : Math.round(100.0 * completed / total);
    }

    public record Step(long id, String title, String description, String notes, String start, String end, String startInput,
                String endInput, ProgressStatus status, String completedAt) { }

    static Step step(LearningStep step) {
        Instant start = step.getPlannedStart().orElse(null);
        Instant end = step.getPlannedEnd().orElse(null);
        return new Step(step.getId().value(), step.getTitle(), step.getDescription().orElse(null),
                step.getNotes().orElse(null), display(start), display(end), local(start), local(end), step.getStatus(),
                display(step.getCompletedAt().orElse(null)));
    }

    private static String local(Instant value) {
        return value == null ? null : DateTimeFormatter.ISO_LOCAL_DATE_TIME.withZone(ZONE)
                .format(value.truncatedTo(ChronoUnit.MILLIS));
    }
}

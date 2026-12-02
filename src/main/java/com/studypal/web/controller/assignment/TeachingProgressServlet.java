package com.studypal.web.controller.assignment;

import com.studypal.application.assignment.query.LecturerAssignmentProgressSummary.StudentProgress;
import com.studypal.domain.model.user.account.Role;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static com.studypal.web.controller.assignment.AssignmentPages.*;

public final class TeachingProgressServlet extends HttpServlet {
    public record Statistics(int students, long completed, long blocked, int percent) { }

    public record Row(String student, Long progressId, String status, String blocker, String completionTime,
                      boolean overdue, String enrollment, boolean feedbackVisible) {
        static Row from(StudentProgress row, Instant deadline, Instant now, boolean feedbackVisible) {
            var id = row.progressId().orElse(null);
            return new Row(row.studentName(), id == null ? null : id.value(), row.status().name(),
                    row.blockerReason().orElse(null), row.completedAt().map(AssignmentPages::display).orElse(null),
                    row.overdue(deadline, now), row.enrollmentStatus().name(), feedbackVisible && id != null);
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        var actor = WebViews.actor(request);
        var id = assignmentId(new RequestParameters(request));
        var components = ApplicationComponents.from(getServletContext());
        var report = components.analytics().teachingReport(actor, id);
        var role = components.authentication().currentIdentity(actor).role();
        var current = report.current();
        var now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        shell(request, role, role == Role.STUDENT, "Student Progress");
        assignmentNavigation(request, id);
        request.setAttribute("assignmentId", id.value());
        request.setAttribute("courseName", report.courseName());
        request.setAttribute("title", report.title());
        request.setAttribute("deadline", display(report.deadline()));
        if (current != null) {
            request.setAttribute("stats", new Statistics(current.activeEnrollmentCount(), current.completedCount(),
                    current.blockedCount(), (int) Math.round(100 * current.completionRate())));
            request.setAttribute("students", current.students().stream()
                    .map(row -> Row.from(row, report.deadline(), now, report.feedbackVisible())).toList());
        }
        request.setAttribute("history", report.history().stream()
                .map(row -> Row.from(row, report.deadline(), now, true)).toList());
        WebViews.render(request, response, "assignment/progress");
    }
}

package com.studypal.web.controller.analytics;

import com.studypal.application.course.query.CourseProgress;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.controller.assignment.StudentLearningPages;
import com.studypal.web.controller.assignment.StudentLearningPages.AssignmentRow;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static com.studypal.web.controller.assignment.StudentLearningPages.percent;

public final class StudentDashboardServlet extends HttpServlet {
    public record CourseRow(long id, String name, String code, int total, int completed, int blocked, long percent) { }

    public record StatusCount(String label, long count, long barHeight) { }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        new RequestParameters(request).requireOnly(Set.of());
        var actor = WebViews.actor(request);
        var components = ApplicationComponents.from(getServletContext());
        var dashboard = components.analytics().studentDashboard(actor);
        var rows = dashboard.assignments().stream().map(StudentLearningPages::row).toList();
        var outstanding = rows.stream().filter(row -> !row.status().isCompleted()).toList();
        var overdue = dashboard.assignments().stream().filter(item -> item.overdue()
                && !item.record().assignment().status().isCompleted()).count();
        int completed = dashboard.courses().stream().mapToInt(CourseProgress::completedAssignments).sum();
        int total = dashboard.courses().stream().mapToInt(CourseProgress::totalAssignments).sum();
        boolean overview = "/student/progress".equals(request.getServletPath());
        request.setAttribute("viewerRole", "STUDENT");
        request.setAttribute("activePage", overview ? "studentProgress" : "dashboard");
        request.setAttribute("pageHeading", overview ? "Study Statistics" : "Student Home");
        request.setAttribute("learningWorkspace", true);
        request.setAttribute("courseRows", dashboard.courses().stream().map(StudentDashboardServlet::course).toList());
        request.setAttribute("coursesCount", dashboard.courses().size());
        request.setAttribute("total", total);
        request.setAttribute("pending", total - completed);
        request.setAttribute("completed", completed);
        request.setAttribute("completion", percent(completed, total));
        request.setAttribute("blocked", dashboard.courses().stream().mapToInt(CourseProgress::blockedAssignments).sum());
        request.setAttribute("overdue", overdue);
        request.setAttribute("statuses", statuses(rows));
        if (overview) {
            request.setAttribute("currentAssignments", rows);
        } else {
            request.setAttribute("focus", outstanding.stream().limit(5).toList());
            request.setAttribute("upcoming", outstanding.stream().filter(row -> row.timing() == null).limit(5).toList());
            request.setAttribute("studentName", components.accounts().profile(actor).fullName());
            request.setAttribute("studentNumber", components.accounts().studentProfile(actor).studentNo().value());
        }
        WebViews.render(request, response, overview ? "analytics/student-progress" : "analytics/student-dashboard");
    }

    private static CourseRow course(CourseProgress row) {
        return new CourseRow(row.courseId().value(), row.courseName(), row.courseCode().value(), row.totalAssignments(),
                row.completedAssignments(), row.blockedAssignments(), percent(row.completedAssignments(), row.totalAssignments()));
    }

    static List<StatusCount> statuses(List<AssignmentRow> assignments) {
        return Arrays.stream(ProgressStatus.values()).map(status -> {
            long count = assignments.stream().filter(row -> row.status() == status).count();
            String label = switch (status) {
                case NOT_STARTED -> "Not Started";
                case IN_PROGRESS -> "In Progress";
                case BLOCKED -> "Blocked";
                case COMPLETED -> "Completed";
            };
            return new StatusCount(label, count, assignments.isEmpty() ? 0 : Math.round(86.0 * count / assignments.size()));
        }).toList();
    }
}

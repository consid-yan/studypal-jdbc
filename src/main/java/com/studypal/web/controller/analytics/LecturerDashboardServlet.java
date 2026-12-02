package com.studypal.web.controller.analytics;

import com.studypal.application.course.query.LecturerDashboard;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;

public final class LecturerDashboardServlet extends HttpServlet {
    private static final DateTimeFormatter DEADLINE = DateTimeFormatter.ofPattern("d MMM uuuu, HH:mm", Locale.ENGLISH)
            .withZone(ZoneId.of("Asia/Singapore"));

    public record AssignmentCard(long id, String title, String courseName, String courseCode,
                                 String deadline, long completed, long enrollments) {
        public long percent() {
            return enrollments == 0 ? 0 : Math.round(100.0 * completed / enrollments);
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        new RequestParameters(request).requireOnly(Set.of());
        var dashboard = ApplicationComponents.from(getServletContext()).analytics()
                .lecturerDashboard(WebViews.actor(request));
        var courses = dashboard.courses();
        var assignments = courses.stream()
                .flatMap(course -> course.assignments().stream().map(assignment -> new AssignmentCard(
                        assignment.id().value(), assignment.title(), course.summary().courseName(),
                        course.summary().courseCode().value(), DEADLINE.format(assignment.deadline()),
                        assignment.completed(), course.summary().activeEnrollmentCount())))
                .toList();
        request.setAttribute("activePage", "dashboard");
        request.setAttribute("courses", courses.stream().map(LecturerDashboard.Course::summary).toList());
        request.setAttribute("assignments", assignments);
        request.setAttribute("enrollments", courses.stream()
                .mapToLong(course -> course.summary().activeEnrollmentCount()).sum());
        WebViews.render(request, response, "analytics/lecturer-dashboard");
    }
}

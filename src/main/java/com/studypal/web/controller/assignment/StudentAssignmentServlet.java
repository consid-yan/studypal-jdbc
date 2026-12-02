package com.studypal.web.controller.assignment;

import com.studypal.domain.id.CourseId;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Set;

import static com.studypal.web.controller.assignment.StudentLearningPages.*;

public final class StudentAssignmentServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        var parameters = new RequestParameters(request);
        var actor = WebViews.actor(request);
        var components = ApplicationComponents.from(getServletContext());
        if (DETAIL.equals(request.getServletPath())) {
            parameters.requireOnly(Set.of("assignmentId", "saved"));
            var id = AssignmentPages.assignmentId(parameters);
            renderDetail(request, response, actor, components, components.progress().learningRecord(actor, id));
            return;
        }

        parameters.requireOnly(Set.of("courseId"));
        var courseId = parameters.optionalId("courseId", CourseId::new).orElse(null);
        var rows = components.analytics().studentLearningRecords(actor).stream()
                .filter(item -> courseId == null || item.record().assignment().courseId().equals(courseId))
                .map(StudentLearningPages::row).toList();
        shell(request, "My Assignments", "assignments");
        if (courseId != null) {
            var course = components.courses().get(actor, courseId);
            request.setAttribute("courseName", course.name());
            request.setAttribute("courseId", course.id().value());
        }
        request.setAttribute("currentAssignments", rows.stream().filter(row -> row.historicalState() == null).toList());
        request.setAttribute("historicalAssignments", rows.stream().filter(row -> row.historicalState() != null).toList());
        WebViews.render(request, response, "learning/list");
    }
}

package com.studypal.web.controller.course;

import com.studypal.application.access.Actor;
import com.studypal.application.course.CourseService.WorkspaceCourse;
import com.studypal.application.course.query.CourseWorkspace.Participation;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.user.account.Role;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

final class CoursePages {
    static final String COURSES = "/courses";
    static final String DETAIL = COURSES + "/detail";
    static final String MEMBERS = COURSES + "/members";
    static final String ASSISTANTS = COURSES + "/assistants";

    private CoursePages() { }

    static CourseId id(RequestParameters params) {
        return params.requiredId("courseId", CourseId::new);
    }

    static String path(String route, CourseId id) {
        return route + "?courseId=" + id.value();
    }

    static void shell(HttpServletRequest request, Role role, String heading) {
        request.setAttribute("viewerRole", role.name());
        request.setAttribute("heading", heading);
        request.setAttribute("activePage", "courses");
        request.setAttribute("courseWorkspace", true);
    }

    static void overview(HttpServletRequest request, WorkspaceCourse detail, String heading) {
        shell(request, detail.viewerRole(), heading);
        request.setAttribute("overview", detail);
        request.setAttribute("course", detail.course());
        request.setAttribute("courseId", detail.course().id().value());
    }

    static void directory(HttpServletRequest request, HttpServletResponse response, ApplicationComponents components,
                          Actor actor) throws ServletException, IOException {
        var params = new RequestParameters(request);
        var role = components.accounts().profile(actor).identity().role();
        shell(request, role, role == Role.ADMIN ? "Course Management" : "My Courses");
        var search = params.optionalString("q").orElse(null);
        var status = params.optionalEnum("status", CourseStatus.class).orElse(null);
        var participation = params.optionalEnum("participation", Participation.class).orElse(null);
        var after = params.optionalId("after", CourseId::new).orElse(null);
        var page = components.courses().workspace(actor, search, status, participation, after);
        request.setAttribute("entries", page.entries());
        request.setAttribute("nextAfter", page.nextAfter());
        request.setAttribute("after", after);
        request.setAttribute("search", search);
        request.setAttribute("status", status == null ? "" : status.name());
        request.setAttribute("participation", participation == null ? "" : participation.name());
        var stats = switch (role) {
            case ADMIN -> components.analytics().administration(actor);
            case LECTURER -> components.analytics().lecturerCourses(actor);
            case STUDENT -> components.analytics().studentCourseTotals(actor);
        };
        request.setAttribute("stats", stats);
        WebViews.render(request, response, role == Role.STUDENT ? "course/student-courses" : "course/workspace-courses");
    }
}

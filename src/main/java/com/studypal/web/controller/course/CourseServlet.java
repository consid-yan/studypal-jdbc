package com.studypal.web.controller.course;

import com.studypal.application.access.Actor;
import com.studypal.application.course.CourseService.Details;
import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.AcademicYear;
import com.studypal.domain.model.course.CourseCode;
import com.studypal.domain.model.course.CourseStatus;
import com.studypal.domain.model.course.Semester;
import com.studypal.domain.model.course.Term;
import com.studypal.domain.model.user.account.Role;
import com.studypal.error.StudyPalException;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

import static com.studypal.web.controller.course.CoursePages.*;

public final class CourseServlet extends HttpServlet {
    private static final String CREATE = COURSES + "/new";
    private static final String EDIT = COURSES + "/edit";
    private static final String TRANSFER = COURSES + "/transfer";
    private static final String ARCHIVE = COURSES + "/archive";

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        var actor = WebViews.actor(request);
        var components = ApplicationComponents.from(getServletContext());
        var params = new RequestParameters(request);
        switch (request.getServletPath()) {
            case COURSES -> directory(request, response, components, actor);
            case ARCHIVE -> WebViews.postOnly(response);
            case CREATE -> form(request, response, components, actor, null);
            case EDIT, TRANSFER -> form(request, response, components, actor, id(params));
            case DETAIL -> detail(request, response, components, actor, id(params));
            default -> throw new IllegalStateException("Unknown course route.");
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        WebViews.bodyOnly(request);
        var actor = WebViews.actor(request);
        var components = ApplicationComponents.from(getServletContext());
        var params = new RequestParameters(request);
        String route = request.getServletPath();
        if (COURSES.equals(route) || DETAIL.equals(route)) {
            response.setHeader("Allow", "GET, HEAD, OPTIONS");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return;
        }
        CourseId id = CREATE.equals(route) ? null : id(params);
        try {
            var courses = components.courses();
            switch (route) {
                case CREATE -> {
                    boolean admin = components.accounts().profile(actor).identity().role() == Role.ADMIN;
                    var lecturer = admin ? params.requiredId("lecturerId", UserId::new)
                            : params.optionalId("lecturerId", UserId::new).orElse(actor.userId());
                    id = courses.create(actor, lecturer, new CourseCode(params.requiredString("courseCode")),
                            details(params)).id();
                }
                case EDIT -> courses.update(actor, id, details(params));
                case TRANSFER -> courses.reassignLecturer(actor, id, params.requiredId("lecturerId", UserId::new));
                case ARCHIVE -> courses.archive(actor, id);
                default -> throw new IllegalStateException("Unknown course mutation.");
            }
        } catch (StudyPalException failure) {
            if (failure.code() == ApplicationErrorCode.COURSE_ARCHIVED) {
                WebViews.message(request, response, 409, "This course has been archived and is read-only.");
                detail(request, response, components, actor, id);
            } else {
                WebViews.formError(request, response, failure, "The course state changed. Check the course details.",
                        null);
                form(request, response, components, actor, id);
            }
            return;
        }
        WebViews.redirectSaved(request, response, path(DETAIL, id));
    }

    static Details details(RequestParameters params) {
        var semester = new Semester(new AcademicYear(params.requiredInt("academicYear")),
                params.requiredEnum("term", Term.class));
        return new Details(params.requiredString("courseName"), semester, params.optionalString("description")
                .orElse(null));
    }

    private static void detail(HttpServletRequest request, HttpServletResponse response,
                               ApplicationComponents components, Actor actor, CourseId id)
            throws ServletException, IOException {
        var overview = components.courses().workspaceCourse(actor, id);
        overview(request, overview, "Course Details");
        WebViews.render(request, response, "course/detail");
    }

    private static void form(HttpServletRequest request, HttpServletResponse response,
                             ApplicationComponents components, Actor actor, CourseId id)
            throws ServletException, IOException {
        String route = request.getServletPath();
        boolean create = CREATE.equals(route);
        boolean transfer = TRANSFER.equals(route);
        Role role;
        if (create) {
            role = components.accounts().profile(actor).identity().role();
            if (role == Role.STUDENT) {
                throw new ApplicationException(ApplicationErrorCode.ACCESS_DENIED, "Course creation is restricted.");
            }
        } else {
            var detail = components.courses().workspaceCourse(actor, id);
            role = detail.viewerRole();
            if (!(transfer ? detail.administrator() : detail.administrator() || detail.responsible())) {
                throw new ApplicationException(ApplicationErrorCode.ACCESS_DENIED, "Course management is restricted.");
            }
            if (detail.course().status() == CourseStatus.ARCHIVED) {
                throw new ApplicationException(ApplicationErrorCode.COURSE_ARCHIVED, "The course is archived.");
            }
            overview(request, detail, transfer ? "Reassign Lecturer" : "Edit Course");
        }
        if (transfer || create && role == Role.ADMIN) {
            var params = new RequestParameters(request);
            var after = params.optionalId("lecturerAfter", UserId::new).orElse(null);
            var choices = components.accountDirectory().eligibleLecturers(actor, after);
            request.setAttribute("lecturers", choices.entries());
            request.setAttribute("nextLecturer", choices.nextAfter().map(UserId::value).orElse(null));
            request.setAttribute("lecturerAfter", after);
            request.setAttribute("chooseLecturer", true);
        }
        request.setAttribute("terms", Term.values());
        request.setAttribute("create", create);
        request.setAttribute("transfer", transfer);
        request.setAttribute("formRoute", route);
        request.setAttribute("formHeading", create ? "Create Course" : request.getAttribute("heading"));
        if (create) {
            directory(request, response, components, actor);
        } else {
            WebViews.render(request, response, "course/form");
        }
    }
}

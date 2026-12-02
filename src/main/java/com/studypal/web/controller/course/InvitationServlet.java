package com.studypal.web.controller.course;

import com.studypal.application.access.Actor;
import com.studypal.error.StudyPalException;
import com.studypal.domain.id.CourseId;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static com.studypal.web.controller.course.CoursePages.*;

public final class InvitationServlet extends HttpServlet {
    private static final String ROUTE = COURSES + "/invitation";
    private static final ZoneId EXPIRATION_ZONE = ZoneId.of("Asia/Singapore");
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss XXX")
            .withZone(EXPIRATION_ZONE);
    private enum Action { GENERATE, REPLACE, REVOKE }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        render(request, response, WebViews.actor(request), id(new RequestParameters(request)));
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        WebViews.bodyOnly(request);
        var actor = WebViews.actor(request);
        var params = new RequestParameters(request);
        var id = id(params);
        var service = ApplicationComponents.from(getServletContext()).courses();
        try {
            switch (params.requiredEnum("action", Action.class)) {
                case GENERATE -> service.generateInvitation(actor, id, expiration(params));
                case REPLACE -> service.replaceInvitation(actor, id, expiration(params));
                case REVOKE -> service.revokeInvitation(actor, id);
            }
        } catch (StudyPalException failure) {
            WebViews.formError(request, response, failure, "The invitation state changed or the course is archived.",
                    null);
            render(request, response, actor, id);
            return;
        }
        WebViews.redirectSaved(request, response, path(ROUTE, id));
    }

    static Instant expiration(RequestParameters params) {
        return params.optionalLocalTimestamp("expiresAt", EXPIRATION_ZONE).orElse(null);
    }

    private void render(HttpServletRequest request, HttpServletResponse response, Actor actor, CourseId id)
            throws ServletException, IOException {
        var courses = ApplicationComponents.from(getServletContext()).courses();
        var current = courses.invitation(actor, id);
        var detail = courses.workspaceCourse(actor, id);
        overview(request, detail, "Course Invitation");
        current.ifPresent(invitation -> {
            request.setAttribute("invitationCode", invitation.code().value());
            request.setAttribute("expiration", invitation.expiresAt().map(DISPLAY::format).orElse("No expiration"));
        });
        WebViews.render(request, response, "course/invitation");
    }
}

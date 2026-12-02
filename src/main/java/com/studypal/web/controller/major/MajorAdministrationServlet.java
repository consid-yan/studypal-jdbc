package com.studypal.web.controller.major;

import com.studypal.application.access.Actor;
import com.studypal.domain.id.MajorId;
import com.studypal.error.StudyPalException;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

public final class MajorAdministrationServlet extends HttpServlet {
    private static final String MAJORS = "/admin/majors";

    private enum Action { CREATE, RENAME, REMOVE }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        render(request, response, WebViews.actor(request));
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        WebViews.bodyOnly(request);
        var actor = WebViews.actor(request);
        var params = new RequestParameters(request);
        var service = ApplicationComponents.from(getServletContext()).majors();
        Action action = null;
        try {
            action = params.requiredEnum("action", Action.class);
            switch (action) {
                case CREATE -> service.create(actor, params.requiredString("name"));
                case RENAME -> service.rename(actor, params.requiredId("majorId", MajorId::new),
                        params.requiredString("name"));
                case REMOVE -> service.remove(actor, params.requiredId("majorId", MajorId::new));
            }
        } catch (StudyPalException failure) {
            WebViews.formError(request, response, failure, action == Action.REMOVE
                    ? "The major cannot be deleted while a student references it."
                    : "The requested change conflicts with the current major directory.",
                    "That major no longer exists.");
            render(request, response, actor);
            return;
        }
        WebViews.redirectSaved(request, response, MAJORS);
    }

    private void render(HttpServletRequest request, HttpServletResponse response, Actor actor)
            throws ServletException, IOException {
        request.setAttribute("majors", ApplicationComponents.from(getServletContext()).majors()
                .listForAdministration(actor));
        request.setAttribute("activePage", "majors");
        WebViews.render(request, response, "major/admin-majors");
    }
}

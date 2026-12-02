package com.studypal.web.controller.assignment;

import com.studypal.error.StudyPalException;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.error.RequestErrorCode;
import com.studypal.web.error.RequestException;
import com.studypal.web.filter.CsrfFilter;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Set;

import static com.studypal.web.controller.assignment.StudentLearningPages.*;

public final class StudentProgressServlet extends HttpServlet {
    enum Action { IN_PROGRESS, BLOCKED, COMPLETED }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        if (NOTES.equals(request.getServletPath())) {
            WebViews.postOnly(response);
            return;
        }
        var params = new RequestParameters(request);
        params.requireOnly(Set.of("assignmentId"));
        var components = ApplicationComponents.from(getServletContext());
        var detail = components.progress().learningRecord(WebViews.actor(request), AssignmentPages.assignmentId(params));
        requireEditable(detail);
        headers(request, detail, "Update Progress");
        WebViews.render(request, response, "learning/progress");
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        WebViews.bodyOnly(request);
        var actor = WebViews.actor(request);
        var params = new RequestParameters(request);
        var components = ApplicationComponents.from(getServletContext());
        var service = components.progress();
        var id = AssignmentPages.progressId(params);
        var assignmentId = service.getOwn(actor, id).progress().getAssignmentId();
        boolean notes = NOTES.equals(request.getServletPath());
        try {
            if (notes) {
                params.requireOnly(Set.of(CsrfFilter.PARAMETER, "progressId", "notes"));
                service.updateNotes(actor, id, params.optionalString("notes").orElse(null));
            } else {
                var action = params.requiredEnum("action", Action.class);
                params.requireOnly(action == Action.BLOCKED ? Set.of(CsrfFilter.PARAMETER, "progressId", "action", "blockerReason")
                        : Set.of(CsrfFilter.PARAMETER, "progressId", "action"));
                switch (action) {
                    case IN_PROGRESS -> service.markInProgress(actor, id);
                    case BLOCKED -> service.reportBlocker(actor, id, params.optionalString("blockerReason").orElse(null));
                    case COMPLETED -> service.complete(actor, id);
                }
            }
        } catch (StudyPalException failure) {
            WebViews.formError(request, response, failure, "This learning record is now read-only.", null);
            var detail = service.learningRecord(actor, assignmentId);
            if (notes || !detail.writable()) {
                renderDetail(request, response, actor, components, detail);
            } else {
                headers(request, detail, "Update Progress");
                WebViews.render(request, response, "learning/progress");
            }
            return;
        }
        WebViews.redirectSaved(request, response, detail(assignmentId));
    }
}

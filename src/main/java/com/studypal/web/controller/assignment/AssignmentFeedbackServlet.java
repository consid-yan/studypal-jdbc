package com.studypal.web.controller.assignment;

import com.studypal.application.access.Actor;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.id.AssignmentFeedbackId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.model.user.account.Role;
import com.studypal.error.StudyPalException;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.filter.CsrfFilter;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Set;

import static com.studypal.application.error.ApplicationErrorCode.ACCESS_DENIED;
import static com.studypal.application.error.ApplicationErrorCode.RESOURCE_NOT_FOUND;
import static com.studypal.web.controller.assignment.AssignmentPages.*;

public final class AssignmentFeedbackServlet extends HttpServlet {
    private static final Set<String> CREATE_FIELDS = Set.of(CsrfFilter.PARAMETER, "progressId", "content");
    private static final Set<String> EDIT_FIELDS = Set.of(CsrfFilter.PARAMETER, "progressId", "feedbackId", "content");
    private static final Set<String> DELETE_FIELDS = Set.of(CsrfFilter.PARAMETER, "progressId", "feedbackId");
    private static final String DELETE_FEEDBACK = FEEDBACK + "/delete";

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        String route = request.getServletPath();
        if (DELETE_FEEDBACK.equals(route)) {
            WebViews.postOnly(response);
            return;
        }
        var actor = WebViews.actor(request);
        var params = new RequestParameters(request);
        var id = progressId(params);
        render(request, response, actor, id, EDIT_FEEDBACK.equals(route) ? feedbackId(params) : null);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        WebViews.bodyOnly(request);
        var actor = WebViews.actor(request);
        var params = new RequestParameters(request);
        String route = request.getServletPath();
        params.requireOnly(switch (route) {
            case FEEDBACK -> CREATE_FIELDS;
            case EDIT_FEEDBACK -> EDIT_FIELDS;
            case DELETE_FEEDBACK -> DELETE_FIELDS;
            default -> throw new IllegalStateException("Unexpected feedback route.");
        });
        var id = progressId(params);
        var item = FEEDBACK.equals(route) ? null : feedbackId(params);
        var service = ApplicationComponents.from(getServletContext()).feedback();
        try {
            switch (route) {
                case FEEDBACK -> service.create(actor, id, params.requiredString("content"));
                case EDIT_FEEDBACK -> service.revise(actor, id, item, params.requiredString("content"));
                case DELETE_FEEDBACK -> service.delete(actor, id, item);
                default -> throw new IllegalStateException("Unexpected feedback route.");
            }
        } catch (StudyPalException failure) {
            WebViews.formError(request, response, failure, "Feedback is read-only in the current course state.",
                    "The selected feedback is unavailable for this student.");
            render(request, response, actor, id, null);
            return;
        }
        WebViews.redirectSaved(request, response, feedback(id));
    }

    private void render(HttpServletRequest request, HttpServletResponse response, Actor actor,
                        AssignmentProgressId id, AssignmentFeedbackId selected) throws ServletException, IOException {
        var components = ApplicationComponents.from(getServletContext());
        var scope = components.feedback().inspectForTeaching(actor, id);
        var role = components.authentication().currentIdentity(actor).role();
        shell(request, role, role == Role.STUDENT, selected == null ? "Teaching Feedback" : "Edit Feedback");
        assignmentNavigation(request, scope.assignmentId());
        request.setAttribute("progressId", id.value());
        request.setAttribute("scope", scope);
        if (selected != null) {
            var entry = scope.entries().stream().filter(row -> row.id().equals(selected)).findFirst()
                    .orElseThrow(() -> new ApplicationException(RESOURCE_NOT_FOUND, "The feedback is unavailable."));
            if (!entry.editable()) {
                throw new ApplicationException(ACCESS_DENIED, "This feedback is read-only.");
            }
            request.setAttribute("selected", entry);
        }
        request.setAttribute("feedback", scope.entries().stream().map(AssignmentPages::displayFeedback).toList());
        WebViews.render(request, response, "assignment/feedback");
    }

    private static AssignmentFeedbackId feedbackId(RequestParameters params) {
        return params.requiredId("feedbackId", AssignmentFeedbackId::new);
    }
}

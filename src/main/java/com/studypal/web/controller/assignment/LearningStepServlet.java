package com.studypal.web.controller.assignment;

import com.studypal.application.access.Actor;
import com.studypal.application.assignment.AssignmentProgressService.LearningRecord;
import com.studypal.application.assignment.LearningStepService.Details;
import com.studypal.application.assignment.LearningStepService.Plan;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.LearningStepId;
import com.studypal.domain.model.assignment.ProgressStatus;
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

import static com.studypal.application.error.ApplicationErrorCode.RESOURCE_NOT_FOUND;
import static com.studypal.web.controller.assignment.AssignmentPages.ZONE;
import static com.studypal.web.controller.assignment.StudentLearningPages.*;

public final class LearningStepServlet extends HttpServlet {
    private static final Set<String> CREATE_FIELDS = Set.of(CsrfFilter.PARAMETER, "assignmentId", "title",
            "description", "start", "end", "notes");
    private static final Set<String> EDIT_FIELDS = Set.of(CsrfFilter.PARAMETER, "assignmentId", "stepId", "title",
            "description", "start", "end", "notes");

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        String path = request.getServletPath();
        if (STEP_STATUS.equals(path) || STEP_DELETE.equals(path)) {
            WebViews.postOnly(response);
            return;
        }
        boolean edit = STEP_EDIT.equals(path);
        var params = new RequestParameters(request);
        params.requireOnly(edit ? Set.of("assignmentId", "stepId") : Set.of("assignmentId"));
        var actor = WebViews.actor(request);
        var components = ApplicationComponents.from(getServletContext());
        var detail = components.progress().learningRecord(actor, AssignmentPages.assignmentId(params));
        requireEditable(detail);
        form(request, response, actor, components, detail, edit ? stepId(params) : null);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        WebViews.bodyOnly(request);
        var actor = WebViews.actor(request);
        var params = new RequestParameters(request);
        var components = ApplicationComponents.from(getServletContext());
        String path = request.getServletPath();
        var id = AssignmentPages.assignmentId(params);
        var detail = components.progress().learningRecord(actor, id);
        var parent = detail.progressId();
        var steps = components.learningSteps();
        LearningStepId step = STEP_ADD.equals(path) ? null : stepId(params);
        try {
            switch (path) {
                case STEP_ADD -> {
                    params.requireOnly(CREATE_FIELDS);
                    steps.create(actor, parent, plan(params));
                }
                case STEP_EDIT -> {
                    params.requireOnly(EDIT_FIELDS);
                    steps.revise(actor, parent, step, plan(params));
                }
                case STEP_STATUS -> {
                    params.requireOnly(Set.of(CsrfFilter.PARAMETER, "assignmentId", "stepId", "status"));
                    steps.changeStatus(actor, parent, step, params.requiredEnum("status", ProgressStatus.class));
                }
                case STEP_DELETE -> {
                    params.requireOnly(Set.of(CsrfFilter.PARAMETER, "assignmentId", "stepId"));
                    steps.delete(actor, parent, step);
                }
                default -> throw new IllegalStateException("Unexpected learning step route.");
            }
        } catch (StudyPalException failure) {
            if (failure instanceof DomainException domain && domain.code() == DomainErrorCode.INVALID_TIME_RANGE) {
                WebViews.message(request, response, 400, "The planned end must be later than the planned start.");
            } else {
                WebViews.formError(request, response, failure, "This learning record is now read-only.", null);
            }
            var current = components.progress().learningRecord(actor, id);
            if (current.writable() && (STEP_ADD.equals(path) || STEP_EDIT.equals(path))) {
                form(request, response, actor, components, current, step);
            } else {
                renderDetail(request, response, actor, components, current);
            }
            return;
        }
        WebViews.redirectSaved(request, response, detail(id));
    }

    private static void form(HttpServletRequest request, HttpServletResponse response, Actor actor,
                             ApplicationComponents components, LearningRecord detail, LearningStepId stepId)
            throws ServletException, IOException {
        headers(request, detail, stepId == null ? "Add Learning Step" : "Edit Learning Step");
        if (stepId != null) {
            var step = components.learningSteps().list(actor, detail.progressId()).stream()
                    .filter(item -> item.getId().equals(stepId)).findFirst().orElseThrow(() ->
                            new ApplicationException(RESOURCE_NOT_FOUND, "The learning step is unavailable."));
            request.setAttribute("editStep", step(step));
        }
        WebViews.render(request, response, "learning/step-form");
    }

    private static LearningStepId stepId(RequestParameters params) {
        return params.requiredId("stepId", LearningStepId::new);
    }

    static Plan plan(RequestParameters params) {
        return new Plan(new Details(params.requiredString("title"), params.optionalString("description").orElse(null)),
                params.optionalLocalTimestamp("start", ZONE).orElse(null),
                params.optionalLocalTimestamp("end", ZONE).orElse(null), params.optionalString("notes").orElse(null));
    }
}

package com.studypal.web.controller.assignment;

import com.studypal.application.access.Actor;
import com.studypal.application.assignment.AssignmentProgressService.LearningRecord;
import com.studypal.application.assignment.port.LearningStepSuggestion;
import com.studypal.application.error.ApplicationException;
import com.studypal.error.StudyPalException;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.error.ErrorMapper;
import com.studypal.web.error.RequestErrorCode;
import com.studypal.web.error.RequestException;
import com.studypal.web.filter.CsrfFilter;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Semaphore;

import static com.studypal.application.error.ApplicationErrorCode.EXTERNAL_SERVICE_FAILURE;
import static com.studypal.web.controller.assignment.StudentLearningPages.*;

public final class LearningPlanningServlet extends HttpServlet {
    private static final Set<String> DECISION_FIELDS = Set.of(CsrfFilter.PARAMETER, "assignmentId", "reviewToken");
    private final Semaphore providerSlots = new Semaphore(4);

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        if (!PLAN_REVIEW.equals(request.getServletPath())) {
            WebViews.postOnly(response);
            return;
        }
        var params = new RequestParameters(request);
        params.requireOnly(Set.of("assignmentId"));
        var components = ApplicationComponents.from(getServletContext());
        var detail = components.progress().learningRecord(WebViews.actor(request), AssignmentPages.assignmentId(params));
        requireEditable(detail);
        showReview(request, response, detail, state(request).read(detail.progressId(), System.nanoTime()));
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        WebViews.bodyOnly(request);
        var actor = WebViews.actor(request);
        var params = new RequestParameters(request);
        var components = ApplicationComponents.from(getServletContext());
        String path = request.getServletPath();
        if (PLAN_REVIEW.equals(path)) {
            response.setHeader("Allow", "GET, HEAD, OPTIONS");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return;
        }
        var detail = components.progress().learningRecord(actor, AssignmentPages.assignmentId(params));
        var state = state(request);
        switch (path) {
            case PLAN_GENERATE -> {
                params.requireOnly(Set.of(CsrfFilter.PARAMETER, "assignmentId"));
                requireEditable(detail);
                generate(request, response, actor, components, detail, state);
            }
            case PLAN_ACCEPT -> {
                requireEditable(detail);
                accept(request, response, actor, components, detail, state, params);
            }
            case PLAN_CANCEL -> {
                params.requireOnly(DECISION_FIELDS);
                state.consume(detail.progressId(), params.requiredString("reviewToken"), System.nanoTime());
                WebViews.redirect(request, response, detail(detail.assignmentId()));
            }
            default -> throw new IllegalStateException("Unexpected planning route.");
        }
    }

    private void generate(HttpServletRequest request, HttpServletResponse response, Actor actor,
                          ApplicationComponents components, LearningRecord detail, SuggestionReview state)
            throws IOException, ServletException {
        if (providerSlots.tryAcquire()) {
            try {
                if (state.begin(System.nanoTime())) {
                    try {
                        var results = components.learningPlanning().suggest(actor, detail.assignmentId());
                        state.store(detail.progressId(), results, System.nanoTime());
                        WebViews.redirect(request, response, PLAN_REVIEW + "?assignmentId=" + detail.assignmentId().value());
                        return;
                    } finally {
                        state.finish();
                    }
                }
            } catch (ApplicationException failure) {
                if (failure.code() != EXTERNAL_SERVICE_FAILURE) {
                    throw failure;
                }
                WebViews.message(request, response, ErrorMapper.status(failure),
                        "AI suggestions are temporarily unavailable. You can still add learning steps manually.");
            } finally {
                providerSlots.release();
            }
        }
        if (request.getAttribute("formError") == null) {
            response.setHeader("Retry-After", Integer.toString(SuggestionReview.WAIT_SECONDS));
            WebViews.message(request, response, 429, "Please wait before requesting AI suggestions again.");
        }
        renderDetail(request, response, actor, components, components.progress().learningRecord(actor, detail.assignmentId()));
    }

    private static void accept(HttpServletRequest request, HttpServletResponse response, Actor actor,
                               ApplicationComponents components, LearningRecord detail, SuggestionReview state,
                               RequestParameters params) throws IOException, ServletException {
        var draft = state.read(detail.progressId(), System.nanoTime());
        String token = params.requiredString("reviewToken");
        if (!draft.token().equals(token)) {
            throw new ApplicationException(com.studypal.application.error.ApplicationErrorCode.CONFLICT,
                    "The suggestion review is no longer available.");
        }
        List<LearningStepSuggestion> selected;
        try {
            selected = selected(params, draft.suggestions().size());
        } catch (StudyPalException failure) {
            WebViews.message(request, response, 400, "Select at least one suggestion and check the selected titles and descriptions.");
            showReview(request, response, detail, draft);
            return;
        }
        state.consume(detail.progressId(), token, System.nanoTime());
        components.learningSteps().acceptSuggestions(actor, detail.progressId(), selected);
        WebViews.redirectSaved(request, response, detail(detail.assignmentId()));
    }

    static List<LearningStepSuggestion> selected(RequestParameters params, int count) {
        var allowed = new HashSet<>(DECISION_FIELDS);
        for (int number = 1; number <= count; number++) {
            allowed.add("select" + number);
            allowed.add("title" + number);
            allowed.add("description" + number);
        }
        params.requireOnly(allowed);
        var selected = new ArrayList<LearningStepSuggestion>();
        for (int number = 1; number <= count; number++) {
            if (params.optionalBoolean("select" + number).orElse(false)) {
                selected.add(new LearningStepSuggestion(params.requiredString("title" + number),
                        params.optionalString("description" + number).orElse(null)));
            }
        }
        if (selected.isEmpty()) {
            throw new RequestException(RequestErrorCode.INVALID_PARAMETER, "Choose at least one suggestion.");
        }
        return List.copyOf(selected);
    }

    private static void showReview(HttpServletRequest request, HttpServletResponse response, LearningRecord detail,
                                   SuggestionReview.Draft draft) throws IOException, ServletException {
        headers(request, detail, "Review AI Suggestions");
        request.setAttribute("suggestions", draft.suggestions());
        request.setAttribute("reviewToken", draft.token());
        WebViews.render(request, response, "learning/review");
    }

    private static SuggestionReview state(HttpServletRequest request) {
        return SuggestionReview.session(request.getSession(false));
    }
}

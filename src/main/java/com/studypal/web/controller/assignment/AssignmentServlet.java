package com.studypal.web.controller.assignment;

import com.studypal.application.access.Actor;
import com.studypal.application.assignment.AssignmentService.Requirements;
import com.studypal.application.course.CourseService.WorkspaceCourse;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.model.assignment.Assignment;
import com.studypal.domain.model.assignment.AssignmentStatus;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.course.CourseStatus;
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
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.studypal.application.error.ApplicationErrorCode.ACCESS_DENIED;
import static com.studypal.application.error.ApplicationErrorCode.CONFLICT;
import static com.studypal.domain.model.assignment.AssignmentStatus.*;
import static com.studypal.web.controller.assignment.AssignmentPages.*;

public final class AssignmentServlet extends HttpServlet {
    private static final Set<String> CREATE_FIELDS = Set.of(
            CsrfFilter.PARAMETER, "courseId", "title", "description", "deadline", "importance");
    private static final Set<String> EDIT_FIELDS = Set.of(
            CsrfFilter.PARAMETER, "assignmentId", "title", "description", "deadline", "importance");
    private static final Set<String> STATE_FIELDS = Set.of(CsrfFilter.PARAMETER, "assignmentId");

    public record Card(long id, String title, String description, String deadline, ImportanceLevel importance,
                       String status) {
        static Card from(Assignment assignment) {
            return new Card(assignment.getId().value(), assignment.getTitle(), assignment.getDescription().orElse(""),
                    display(assignment.getDeadline()), assignment.getImportance(), assignment.getStatus().name());
        }
    }

    public record Group(String status, String title, List<Card> rows) { }

    public record Actions(boolean editDraft, boolean publish, boolean revise, boolean progress) {
        static Actions forView(Actor actor, WorkspaceCourse scope, Assignment assignment) {
            boolean active = scope.course().status() == CourseStatus.ACTIVE;
            boolean lecturer = scope.responsible();
            var state = assignment.getStatus();
            return new Actions(active && state == DRAFT && (lecturer || (scope.entry().assistant()
                    && assignment.getCreatorId().equals(actor.userId()))),
                    active && lecturer && state == DRAFT, active && lecturer && state == PUBLISHED,
                    ((lecturer || scope.entry().assistant()) && state == PUBLISHED) || (lecturer && state == CANCELLED));
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        var actor = WebViews.actor(request);
        var params = new RequestParameters(request);
        var components = ApplicationComponents.from(getServletContext());
        switch (request.getServletPath()) {
            case LIST -> listPage(request, response, actor, params, components);
            case DETAIL -> {
                detailPage(request, response, actor, components, assignmentId(params));
            }
            case CREATE -> createPage(request, response, actor, components, courseId(params));
            case EDIT, REVISE -> editPage(request, response, actor, components, assignmentId(params));
            default -> WebViews.postOnly(response);
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        WebViews.bodyOnly(request);
        var actor = WebViews.actor(request);
        var params = new RequestParameters(request);
        var components = ApplicationComponents.from(getServletContext());
        switch (request.getServletPath()) {
            case CREATE -> create(request, response, actor, params, components);
            case EDIT, REVISE -> edit(request, response, actor, params, components);
            case DELETE, PUBLISH, CANCEL -> transition(request, response, actor, params, components);
            default -> {
                response.setHeader("Allow", "GET, HEAD, OPTIONS");
                response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            }
        }
    }

    private static void listPage(HttpServletRequest request, HttpServletResponse response, Actor actor,
                                 RequestParameters params, ApplicationComponents components)
            throws ServletException, IOException {
        var course = params.optionalId("courseId", CourseId::new);
        if (course.isEmpty()) {
            var role = components.authentication().currentIdentity(actor).role();
            if (role == Role.ADMIN) {
                throw denied();
            }
            shell(request, role, false, "Assignments");
            request.setAttribute("courses", components.courses().list(actor));
        } else {
            var scope = components.courses().workspaceCourse(actor, course.get());
            if (scope.administrator()) {
                throw denied();
            }
            workspace(request, scope, "Assignments");
            boolean canCreate = canCreate(scope);
            request.setAttribute("canCreate", canCreate);
            if (canCreate) {
                form(request, CREATE, "Create Draft");
            }
            var byStatus = components.assignments().list(actor, course.get()).stream().map(Card::from)
                    .collect(Collectors.groupingBy(Card::status));
            request.setAttribute("groups", List.of(
                    group(byStatus, PUBLISHED, "Published Assignments"),
                    group(byStatus, DRAFT, "Drafts"),
                    group(byStatus, CANCELLED, "Cancelled Assignments")));
        }
        WebViews.render(request, response, "assignment/list");
    }

    private static Group group(Map<String, List<Card>> byStatus, AssignmentStatus status, String title) {
        return new Group(status.name(), title, byStatus.getOrDefault(status.name(), List.of()));
    }

    private static void detailPage(HttpServletRequest request, HttpServletResponse response, Actor actor,
                                   ApplicationComponents components, AssignmentId id)
            throws ServletException, IOException {
        var assignment = components.assignments().get(actor, id);
        var scope = components.courses().workspaceCourse(actor, assignment.getCourseId());
        workspace(request, scope, "Assignment Detail");
        assignmentNavigation(request, id);
        request.setAttribute("assignment", Card.from(assignment));
        request.setAttribute("actions", Actions.forView(actor, scope, assignment));
        request.setAttribute("archived", scope.course().status() == CourseStatus.ARCHIVED);
        if (scope.responsible() || scope.entry().assistant()) {
            request.setAttribute("creator", components.assignments().teachingCreatorName(actor, id));
        }
        if (scope.viewerRole() == Role.STUDENT) {
            request.setAttribute("studentFeedback", components.feedback().inspectForStudent(actor, id).stream()
                    .map(AssignmentPages::displayFeedback).toList());
        }
        WebViews.render(request, response, "assignment/detail");
    }

    private static boolean canCreate(WorkspaceCourse scope) {
        return scope.course().status() == CourseStatus.ACTIVE && (scope.responsible() || scope.entry().assistant());
    }

    private static void createPage(HttpServletRequest request, HttpServletResponse response, Actor actor,
                                   ApplicationComponents components, CourseId id)
            throws ServletException, IOException {
        var scope = components.courses().workspaceCourse(actor, id);
        if (!scope.responsible() && !scope.entry().assistant()) {
            throw denied();
        }
        if (!canCreate(scope)) {
            throw new ApplicationException(CONFLICT, "This course is archived.");
        }
        workspace(request, scope, "Create Draft");
        form(request, CREATE, "Create Draft");
        WebViews.render(request, response, "assignment/form");
    }

    private static void editPage(HttpServletRequest request, HttpServletResponse response, Actor actor,
                                 ApplicationComponents components, AssignmentId id)
            throws ServletException, IOException {
        var assignment = components.assignments().get(actor, id);
        var scope = components.courses().workspaceCourse(actor, assignment.getCourseId());
        boolean revise = REVISE.equals(request.getServletPath());
        var actions = Actions.forView(actor, scope, assignment);
        if (!(revise ? actions.revise() : actions.editDraft())) {
            throw denied();
        }
        String heading = revise ? "Revise Published Assignment" : "Edit Draft";
        workspace(request, scope, heading);
        assignmentNavigation(request, id);
        request.setAttribute("assignment", Card.from(assignment));
        request.setAttribute("revising", revise);
        form(request, revise ? REVISE : EDIT, heading);
        WebViews.render(request, response, "assignment/form");
    }

    private static void form(HttpServletRequest request, String route, String heading) {
        request.setAttribute("formRoute", route);
        request.setAttribute("formHeading", heading);
        request.setAttribute("importance", ImportanceLevel.values());
    }

    private static void create(HttpServletRequest request, HttpServletResponse response, Actor actor,
                               RequestParameters params, ApplicationComponents components)
            throws ServletException, IOException {
        params.requireOnly(CREATE_FIELDS);
        var id = courseId(params);
        try {
            var created = components.assignments().createDraft(actor, id, requirements(params, null));
            WebViews.redirectSaved(request, response, detail(created.getId()));
        } catch (StudyPalException failure) {
            WebViews.formError(request, response, failure, "The course is no longer open for drafts.", null);
            if (canCreate(components.courses().workspaceCourse(actor, id))) {
                createPage(request, response, actor, components, id);
            } else {
                listPage(request, response, actor, params, components);
            }
        }
    }

    private static void edit(HttpServletRequest request, HttpServletResponse response, Actor actor,
                             RequestParameters params, ApplicationComponents components)
            throws ServletException, IOException {
        params.requireOnly(EDIT_FIELDS);
        var id = assignmentId(params);
        var service = components.assignments();
        boolean revise = REVISE.equals(request.getServletPath());
        var current = service.get(actor, id);
        try {
            var requirements = requirements(params, current.getDeadline());
            if (revise) {
                service.revisePublished(actor, id, requirements);
            } else {
                service.updateDraft(actor, id, requirements);
            }
            WebViews.redirectSaved(request, response, detail(id));
        } catch (StudyPalException failure) {
            if (revise && failure instanceof DomainException domain && domain.code() == DomainErrorCode.INVALID_TIME_RANGE) {
                WebViews.message(request, response, HttpServletResponse.SC_BAD_REQUEST,
                        "Keep the current deadline or extend it to a later date and time.");
            } else {
                WebViews.formError(request, response, failure, "The assignment can no longer be edited here.", null);
            }
            var scope = components.courses().workspaceCourse(actor, current.getCourseId());
            var actions = Actions.forView(actor, scope, service.get(actor, id));
            if (revise ? actions.revise() : actions.editDraft()) {
                editPage(request, response, actor, components, id);
            } else {
                detailPage(request, response, actor, components, id);
            }
        }
    }

    private static void transition(HttpServletRequest request, HttpServletResponse response, Actor actor,
                                   RequestParameters params, ApplicationComponents components)
            throws ServletException, IOException {
        params.requireOnly(STATE_FIELDS);
        var id = assignmentId(params);
        var service = components.assignments();
        String destination;
        try {
            switch (request.getServletPath()) {
                case DELETE -> {
                    var assignment = service.get(actor, id);
                    service.deleteDraft(actor, id);
                    destination = list(assignment.getCourseId());
                }
                case PUBLISH -> {
                    service.publish(actor, id);
                    destination = detail(id);
                }
                case CANCEL -> {
                    service.cancel(actor, id);
                    destination = detail(id);
                }
                default -> throw new IllegalStateException("Unexpected assignment route.");
            }
        } catch (StudyPalException failure) {
            WebViews.formError(request, response, failure,
                    "The assignment or course state changed. Review the current assignment.", null);
            detailPage(request, response, actor, components, id);
            return;
        }
        WebViews.redirectSaved(request, response, destination);
    }

    static Requirements requirements(RequestParameters params, Instant currentDeadline) {
        Instant deadline = currentDeadline == null ? params.requiredLocalTimestamp("deadline", ZONE)
                : params.optionalLocalTimestamp("deadline", ZONE).orElse(currentDeadline);
        return new Requirements(params.requiredString("title"), params.optionalString("description").orElse(null),
                deadline, params.requiredEnum("importance", ImportanceLevel.class));
    }

    private static ApplicationException denied() {
        return new ApplicationException(ACCESS_DENIED, "Access denied.");
    }
}

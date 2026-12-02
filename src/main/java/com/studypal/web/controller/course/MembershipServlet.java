package com.studypal.web.controller.course;

import com.studypal.application.access.Actor;
import com.studypal.application.course.query.CourseWorkspace.RosterGroup;
import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.domain.model.course.InvitationCode;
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

public final class MembershipServlet extends HttpServlet {
    private static final String MUTATION = COURSES + "/membership";
    private enum Action { JOIN, WITHDRAW, REMOVE, REINSTATE, APPOINT, REVOKE }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        if (MUTATION.equals(request.getServletPath())) {
            WebViews.postOnly(response);
            return;
        }
        var params = new RequestParameters(request);
        var components = ApplicationComponents.from(getServletContext());
        var actor = WebViews.actor(request);
        var id = id(params);
        var after = params.optionalId("after", UserId::new).orElse(null);
        if (ASSISTANTS.equals(request.getServletPath())) {
            candidates(request, response, components, actor, id, params.optionalString("q").orElse(null), after);
        } else {
            roster(request, response, components, actor, id,
                    params.optionalEnum("group", RosterGroup.class).orElse(RosterGroup.ENROLLMENTS),
                    params.optionalEnum("enrollmentStatus", EnrollmentStatus.class).orElse(null), after);
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        WebViews.bodyOnly(request);
        if (!MUTATION.equals(request.getServletPath())) {
            response.setHeader("Allow", "GET, HEAD, OPTIONS");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return;
        }
        var params = new RequestParameters(request);
        var actor = WebViews.actor(request);
        var components = ApplicationComponents.from(getServletContext());
        var memberships = components.memberships();
        var action = params.requiredEnum("action", Action.class);
        CourseId id = action == Action.JOIN ? null : id(params);
        try {
            if (action == Action.JOIN) {
                id = memberships.joinCourse(actor, new InvitationCode(params.requiredString("invitationCode")))
                        .courseId();
            } else {
                switch (action) {
                    case WITHDRAW -> memberships.withdrawFromCourse(actor, id);
                    case REMOVE -> memberships.removeStudent(actor, id, target(params));
                    case REINSTATE -> memberships.reinstateStudent(actor, id, target(params));
                    case APPOINT -> memberships.appointTeachingAssistant(actor, id, target(params));
                    case REVOKE -> memberships.revokeTeachingAssistant(actor, id, target(params));
                    case JOIN -> throw new IllegalStateException("Join requires an invitation.");
                }
            }
        } catch (StudyPalException failure) {
            WebViews.formError(request, response, failure, conflictMessage(action, failure),
                    action == Action.JOIN ? "The invitation is invalid or expired." : null);
            switch (action) {
                case JOIN -> directory(request, response, components, actor);
                case WITHDRAW -> {
                    overview(request, components.courses().workspaceCourse(actor, id), "Course Details");
                    WebViews.render(request, response, "course/detail");
                }
                case APPOINT -> {
                    if (failure.code() == ApplicationErrorCode.COURSE_ARCHIVED) {
                        roster(request, response, components, actor, id, RosterGroup.ASSISTANTS, null, null);
                    } else {
                        candidates(request, response, components, actor, id, null, null);
                    }
                }
                default -> roster(request, response, components, actor, id, group(action), null, null);
            }
            return;
        }

        var destination = switch (action) {
            case JOIN, WITHDRAW -> path(DETAIL, id);
            default -> path(MEMBERS, id) + "&group=" + group(action).name();
        };
        WebViews.redirectSaved(request, response, destination);
    }

    private static UserId target(RequestParameters params) {
        return params.requiredId("studentId", UserId::new);
    }

    private static RosterGroup group(Action action) {
        return action == Action.APPOINT || action == Action.REVOKE ? RosterGroup.ASSISTANTS : RosterGroup.ENROLLMENTS;
    }

    private static String conflictMessage(Action action, StudyPalException failure) {
        if (failure.code() == ApplicationErrorCode.COURSE_ARCHIVED) {
            return action == Action.JOIN ? "The invitation is invalid or expired."
                    : "This course has been archived and is read-only.";
        }
        return switch (action) {
            case JOIN -> failure.code() == ApplicationErrorCode.ALREADY_ENROLLED
                    ? "You are already enrolled in this course."
                    : "An assistant appointment or removed enrollment prevents joining this course.";
            case APPOINT -> "The student is already enrolled or appointed in this course.";
            case REINSTATE -> "Only a removed enrollment without a current assistant appointment can be reinstated.";
            default -> "The membership state changed. Review the current membership.";
        };
    }

    private static void roster(HttpServletRequest request, HttpServletResponse response, ApplicationComponents components,
                               Actor actor, CourseId id, RosterGroup group, EnrollmentStatus status, UserId after)
            throws ServletException, IOException {
        var roster = components.memberships().roster(actor, id, group, status, after);
        overview(request, components.courses().workspaceCourse(actor, id), "Course Membership");
        request.setAttribute("roster", roster);
        request.setAttribute("group", group.name());
        request.setAttribute("enrollmentStatus", status == null ? "" : status.name());
        request.setAttribute("enrollmentStatuses", EnrollmentStatus.values());
        request.setAttribute("after", after);
        WebViews.render(request, response, "course/members");
    }

    private static void candidates(HttpServletRequest request, HttpServletResponse response,
                                   ApplicationComponents components, Actor actor, CourseId id, String search, UserId after)
            throws ServletException, IOException {
        var candidates = components.memberships().assistantCandidates(actor, id, search, after);
        overview(request, components.courses().workspaceCourse(actor, id), "Appoint Teaching Assistant");
        request.setAttribute("candidates", candidates);
        request.setAttribute("search", search);
        request.setAttribute("after", after);
        WebViews.render(request, response, "course/assistants");
    }
}

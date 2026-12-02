package com.studypal.web.controller.assignment;

import com.studypal.application.assignment.AssignmentFeedbackService;
import com.studypal.application.course.CourseService.WorkspaceCourse;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.model.user.account.Role;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.http.HttpServletRequest;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

final class AssignmentPages {
    static final String LIST = "/assignments";
    static final String DETAIL = LIST + "/detail";
    static final String CREATE = LIST + "/new";
    static final String EDIT = LIST + "/edit";
    static final String DELETE = LIST + "/delete";
    static final String PUBLISH = LIST + "/publish";
    static final String REVISE = LIST + "/revise";
    static final String CANCEL = LIST + "/cancel";
    static final String PROGRESS = LIST + "/progress";
    static final String FEEDBACK = LIST + "/feedback";
    static final String EDIT_FEEDBACK = FEEDBACK + "/edit";
    static final ZoneId ZONE = ZoneId.of("Asia/Singapore");
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(ZONE);

    private AssignmentPages() { }

    public record FeedbackEntry(long id, String author, String content, String created, String updated,
                                boolean editable) { }

    static FeedbackEntry displayFeedback(AssignmentFeedbackService.FeedbackEntry entry) {
        return new FeedbackEntry(entry.id().value(), entry.authorName(), entry.content(), display(entry.createdAt()),
                display(entry.updatedAt()), entry.editable());
    }

    static CourseId courseId(RequestParameters params) {
        return params.requiredId("courseId", CourseId::new);
    }

    static AssignmentId assignmentId(RequestParameters params) {
        return params.requiredId("assignmentId", AssignmentId::new);
    }

    static AssignmentProgressId progressId(RequestParameters params) {
        return params.requiredId("progressId", AssignmentProgressId::new);
    }

    static String list(CourseId id) {
        return LIST + "?courseId=" + id.value();
    }

    static String detail(AssignmentId id) {
        return DETAIL + "?assignmentId=" + id.value();
    }

    static String feedback(AssignmentProgressId id) {
        return FEEDBACK + "?progressId=" + id.value();
    }

    static String display(Instant value) {
        return value == null ? null : DISPLAY.format(value).replace('T', ' ');
    }

    static void workspace(HttpServletRequest request, WorkspaceCourse scope, String heading) {
        shell(request, scope.viewerRole(), scope.entry().assistant(), heading);
        request.setAttribute("courseId", scope.course().id().value());
        request.setAttribute("courseName", scope.course().name());
        request.setAttribute("courseCode", scope.course().code().value());
    }

    static void shell(HttpServletRequest request, Role role, boolean assistant, String heading) {
        request.setAttribute("viewerRole", assistant ? Role.LECTURER.name() : role.name());
        request.setAttribute("teachingAssistant", assistant);
        request.setAttribute("pageHeading", heading);
        request.setAttribute("activePage", "assignments");
        request.setAttribute("courseWorkspace", true);
    }

    static void assignmentNavigation(HttpServletRequest request, AssignmentId id) {
        request.setAttribute("assignmentLinkId", id.value());
        request.setAttribute("activePage", "assignmentDetail");
    }
}

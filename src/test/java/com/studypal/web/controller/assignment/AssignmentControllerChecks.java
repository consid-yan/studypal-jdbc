package com.studypal.web.controller.assignment;

import com.studypal.application.assignment.query.LecturerAssignmentProgressSummary.StudentProgress;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.assignment.ImportanceLevel;
import com.studypal.domain.model.assignment.ProgressStatus;
import com.studypal.domain.model.course.EnrollmentStatus;
import com.studypal.domain.model.user.account.EmailAddress;
import com.studypal.web.error.RequestException;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.http.HttpServletRequest;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

public final class AssignmentControllerChecks {
    public static void main(String[] args) {
        var deadline = Instant.parse("2027-01-01T00:15:30.123456Z");
        for (ImportanceLevel level : ImportanceLevel.values()) {
            var expected = AssignmentServlet.requirements(params(Map.of("title", new String[]{" 学习 "},
                    "description", new String[]{"Keep <text>"},
                    "deadline", new String[]{"2027-01-01T08:15:30.123456"}, "importance", new String[]{level.name()})), null);
            check(expected.deadline().equals(deadline) && expected.importance() == level
                    && expected.title().equals(" 学习 ") && expected.description().equals("Keep <text>"),
                    "Local deadline and all five levels reach Application with the entered text");
        }
        var unchanged = AssignmentServlet.requirements(params(Map.of("title", new String[]{"Edit"},
                "importance", new String[]{"VERY_LOW"}, "deadline", new String[]{""})), deadline);
        check(unchanged.deadline().equals(deadline), "A blank edit deadline preserves database precision");
        rejects(() -> AssignmentServlet.requirements(params(Map.of("title", new String[]{"Edit"},
                "importance", new String[]{"HIGH"}, "deadline", new String[]{"2027-01-01T00:15:30Z"})), deadline));
        rejects(() -> AssignmentPages.assignmentId(params(Map.of("assignmentId", new String[]{"1", "2"}))));
        rejects(() -> AssignmentPages.progressId(params(Map.of("progressId", new String[]{"0"}))));

        var completed = new StudentProgress(new UserId(4), "Student", new EmailAddress("student@example.test"),
                Optional.of(new AssignmentProgressId(5)), ProgressStatus.COMPLETED, Optional.empty(),
                Optional.of(deadline), EnrollmentStatus.ACTIVE);
        var onTime = TeachingProgressServlet.Row.from(completed, deadline, deadline.plusSeconds(10), true);
        check(!onTime.overdue() && onTime.feedbackVisible() && onTime.completionTime().contains("+08:00"),
                "Completion exactly at the deadline remains on time");
        check(TeachingProgressServlet.Row.from(completed, deadline.minusNanos(1), deadline, true).overdue(),
                "Completion after the deadline is overdue");
        var missing = new StudentProgress(new UserId(4), "Student", new EmailAddress("student@example.test"),
                Optional.empty(), ProgressStatus.NOT_STARTED, Optional.empty(), Optional.empty(), EnrollmentStatus.ACTIVE);
        var pastDue = TeachingProgressServlet.Row.from(missing, deadline, deadline.plusSeconds(1), true);
        check(pastDue.overdue() && !pastDue.feedbackVisible() && pastDue.progressId() == null,
                "Missing progress has a display status and no feedback target");
        System.out.println("AssignmentControllerChecks passed");
    }

    private static RequestParameters params(Map<String, String[]> fields) {
        var request = (HttpServletRequest) Proxy.newProxyInstance(AssignmentControllerChecks.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) -> fields.get((String) args[0]));
        return new RequestParameters(request);
    }

    private static void rejects(Runnable call) {
        try {
            call.run();
        } catch (RequestException expected) {
            return;
        }
        throw new AssertionError("Malformed input was accepted");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

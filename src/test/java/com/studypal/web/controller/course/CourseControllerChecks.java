package com.studypal.web.controller.course;

import com.studypal.domain.model.course.Term;
import com.studypal.web.error.RequestErrorCode;
import com.studypal.web.error.RequestException;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.http.HttpServletRequest;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.Map;

public final class CourseControllerChecks {
    public static void main(String[] args) {
        var form = params(Map.of("courseName", new String[]{"学习"}, "academicYear", new String[]{"2026"},
                "term", new String[]{"SPRING"}, "description", new String[]{" Description "}));
        var details = CourseServlet.details(form);
        check(details.name().equals("学习") && details.semester().academicYear().startYear() == 2026
                && details.semester().term() == Term.SPRING && details.description().equals(" Description "),
                "Controller builds a typed semester and preserves Unicode and raw text");
        check(CoursePages.id(params(Map.of("courseId", new String[]{"9223372036854775807"}))).value()
                == Long.MAX_VALUE, "Typed CourseId supports the full positive long range");
        invalid(() -> CoursePages.id(params(Map.of("courseId", new String[]{"1", "2"}))));
        invalid(() -> CourseServlet.details(params(Map.of("academicYear", new String[]{"2026"},
                "term", new String[]{"spring"}, "courseName", new String[]{"Course"}))));
        check(InvitationServlet.expiration(params(Map.of())) == null, "Expiration may be omitted");
        check(InvitationServlet.expiration(params(Map.of("expiresAt", new String[]{"2027-01-01T08:00:00"})))
                .equals(Instant.parse("2027-01-01T00:00:00Z")), "Expiration uses the documented Singapore zone");
        invalid(() -> InvitationServlet.expiration(params(Map.of("expiresAt", new String[]{"2027-01-01 08:00"}))));
        System.out.println("CourseControllerChecks passed");
    }

    private static RequestParameters params(Map<String, String[]> values) {
        var request = (HttpServletRequest) Proxy.newProxyInstance(CourseControllerChecks.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) -> values.get((String) args[0]));
        return new RequestParameters(request);
    }

    private static void invalid(Runnable call) {
        try {
            call.run();
            throw new AssertionError("Malformed form must be rejected");
        } catch (RequestException failure) {
            check(failure.code() == RequestErrorCode.INVALID_PARAMETER, "Correct typed request error");
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

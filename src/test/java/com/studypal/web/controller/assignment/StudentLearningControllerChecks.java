package com.studypal.web.controller.assignment;

import com.studypal.application.assignment.port.LearningStepSuggestion;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentProgressId;
import com.studypal.web.error.RequestException;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.http.HttpServletRequest;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

public final class StudentLearningControllerChecks {
    public static void main(String[] args) throws Exception {
        var plan = LearningStepServlet.plan(params(Map.of("title", vals("复习"), "notes", vals("<tag>"),
                "end", vals("2027-05-01T11:00:30.123456"))));
        check(plan.start() == null && plan.end().equals(Instant.parse("2027-05-01T03:00:30.123456Z"))
                && plan.notes().equals("<tag>"), "Optional scheduling retains the selected instant and plain text");
        rejects(RequestException.class, () -> LearningStepServlet.plan(params(Map.of("title", vals("Step"),
                "start", vals("2027-05-01T11:00:00Z")))));
        check(StudentLearningPages.percent(0, 0) == 0 && StudentLearningPages.percent(2, 3) == 67, "Zero-safe ratios");

        var selected = LearningPlanningServlet.selected(params(Map.of("select2", vals("true"), "title2", vals("Edited"),
                "title1", vals(""), "description2", vals("<script>x</script>"))), 2);
        check(selected.equals(List.of(new LearningStepSuggestion("Edited", "<script>x</script>"))),
                "Accept only explicitly selected, edited plain-text input");
        rejects(RequestException.class, () -> LearningPlanningServlet.selected(params(Map.of("select3", vals("true"))), 2));
        rejects(RequestException.class, () -> LearningPlanningServlet.selected(params(Map.of("select1", vals("true", "false"))), 1));
        rejects(DomainException.class, () -> LearningPlanningServlet.selected(params(Map.of("select1", vals("true"),
                "title1", vals("x".repeat(201)))), 1));

        var state = new SuggestionReview();
        var first = new AssignmentProgressId(1);
        var second = new AssignmentProgressId(2);
        long now = Duration.ofDays(1).toNanos();
        check(state.begin(now) && !state.begin(now), "One in-flight request per session");
        state.finish();
        check(!state.begin(now + Duration.ofSeconds(9).toNanos()) && state.begin(now + Duration.ofSeconds(10).toNanos()),
                "Cooldown expires without waiting on wall-clock time");
        state.finish();
        state.store(first, selected, now);
        String token = state.read(first, now).token();
        rejects(ApplicationException.class, () -> state.consume(second, token, now));
        rejects(ApplicationException.class, () -> state.consume(first, "wrong", now));
        Callable<Boolean> submit = () -> {
            try {
                state.consume(first, token, now);
                return true;
            } catch (ApplicationException expired) {
                return false;
            }
        };
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var outcomes = workers.invokeAll(List.of(submit, submit));
            check(outcomes.getFirst().get() != outcomes.getLast().get(), "A review is consumed at most once");
        }
        state.store(first, selected, now);
        rejects(ApplicationException.class, () -> state.read(first, now + Duration.ofMinutes(10).toNanos()));
        System.out.println("StudentLearningControllerChecks passed");
    }

    private static String[] vals(String... values) {
        return values;
    }

    private static RequestParameters params(Map<String, String[]> fields) {
        var request = (HttpServletRequest) Proxy.newProxyInstance(StudentLearningControllerChecks.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getParameterNames" -> Collections.enumeration(fields.keySet());
                    case "getParameterValues" -> fields.get(args[0]);
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        return new RequestParameters(request);
    }

    private static <T extends RuntimeException> void rejects(Class<T> type, Runnable task) {
        try {
            task.run();
        } catch (RuntimeException failure) {
            if (type.isInstance(failure)) {
                return;
            }
            throw failure;
        }
        throw new AssertionError("Expected " + type.getSimpleName());
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

package com.studypal.web.bootstrap;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studypal.infrastructure.config.DatabaseConfig;
import com.sun.net.httpserver.HttpServer;
import org.apache.catalina.startup.Tomcat;

import java.net.CookieManager;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

import static com.studypal.web.bootstrap.WebHttpChecks.csrf;
import static com.studypal.web.bootstrap.WebInfrastructureChecks.check;

public final class StudentLearningHttpChecks {
    private static final String DETAIL = "/learning/detail?assignmentId=";
    private static final String PROGRESS = "/learning/progress";
    private static final String NOTES = PROGRESS + "/notes";
    private static final String STEP = "/learning/steps/";
    private static final String PLAN = "/learning/plan/";
    private static final String DESCRIPTION = "Submit an EER diagram, relational schema, and a short explanation of the key constraints.";
    private static final String PRIVATE = "Only me <script>private()</script>";
    private static final String BLOCKER = "Teacher sees <script>blocker()</script>";
    private static final String MOCK_KEY = "synthetic-loopback-w05-only";
    private static final ObjectMapper JSON = new ObjectMapper();

    public static void main(String[] args) throws Exception {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use disposable schema fixtures");
        var mode = new AtomicReference<>("valid");
        var requests = new AtomicInteger();
        var providerError = new AtomicReference<Throwable>();
        var mock = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            mock.setExecutor(threads);
            mock.createContext("/chat/completions", exchange -> {
                String responseMode = mode.get();
                requests.incrementAndGet();
                try (exchange) {
                    var payload = JSON.readTree(exchange.getRequestBody().readAllBytes());
                    var content = JSON.readTree(payload.at("/messages/1/content").asText());
                    check(content.size() == 2 && content.path("title").asText().equals("Design a library catalogue")
                            && content.path("description").asText().equals(DESCRIPTION), "Provider receives assignment content only");
                    check(("Bearer " + MOCK_KEY).equals(exchange.getRequestHeaders().getFirst("Authorization")), "Loopback credential");
                    confirmNoAssignmentLock();
                    if (responseMode.equals("timeout")) {
                        Thread.sleep(2500);
                    }
                    String suggestions = responseMode.equals("invalid") ? """
                            {"suggestions":[{"title":" "}]}
                            """ : """
                            {"suggestions":[{"title":"<script>aiTitle()</script>","description":"</textarea><script>ai()</script>"},
                                            {"title":"Unselected suggestion","description":"Second option"}]}
                            """;
                    byte[] response = (responseMode.equals("failure") ? "raw-provider-diagnostic " + MOCK_KEY
                            : JSON.writeValueAsString(Map.of("choices", List.of(Map.of("message", Map.of("content", suggestions))))))
                            .getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(responseMode.equals("failure") ? 503 : 200, response.length);
                    exchange.getResponseBody().write(response);
                } catch (Exception | AssertionError failure) {
                    if (!(responseMode.equals("timeout") && failure instanceof java.io.IOException)) {
                        providerError.compareAndSet(null, failure);
                    }
                }
            });
            mock.start();
            System.setProperty("studypal.web.allowLocalHttp", "true");
            System.setProperty("studypal.ai.enabled", "true");
            System.setProperty("studypal.ai.apiUrl", "http://127.0.0.1:" + mock.getAddress().getPort());
            System.setProperty("studypal.ai.apiKey", MOCK_KEY);
            System.clearProperty("studypal.ai.model");
            System.setProperty("studypal.ai.connectTimeoutMs", "500");
            System.setProperty("studypal.ai.requestTimeoutMs", "1000");
            deployed(mode, requests, threads);
            check(providerError.get() == null, "Mock provider check failed: " + providerError.get());
        } finally {
            mock.stop(0);
        }
        System.out.println("StudentLearningHttpChecks passed");
    }

    private static void deployed(AtomicReference<String> mode, AtomicInteger requests,
                                 java.util.concurrent.ExecutorService threads) throws Exception {
        var server = new Tomcat();
        var baseDirectory = Files.createTempDirectory("studypal-w05-tomcat-");
        Files.createDirectory(baseDirectory.resolve("webapps"));
        server.setBaseDir(baseDirectory.toString());
        server.setPort(0);
        var connector = server.getConnector();
        connector.setProperty("address", "127.0.0.1");
        var context = server.addWebapp("/w05", Path.of("target/studypal.war").toAbsolutePath().toString());
        try {
            server.start();
            check(context.getState().isAvailable(), "StudyPal WAR deployed");
            String base = "http://127.0.0.1:" + connector.getLocalPort() + "/w05";
            try (var anonymous = new Browser(base); var student = new Browser(base).login("demo.student");
                 var lecturer = new Browser(base).login("demo.lecturer"); var assistant = new Browser(base).login("demo.assistant");
                 var admin = new Browser(base).login("demo.admin"); var taylor = new Browser(base).login("demo.taylor")) {
                anonymous.get("/student", 401);
                lecturer.get(DETAIL + 1, 403);
                admin.get("/learning", 403);
                for (String path : List.of("/student-home.jsp", "/sub-tasks.jsp", "/task-detail.jsp", "/study-statistics.jsp",
                        "/WEB-INF/views/learning/detail.jsp", "/WEB-INF/views/analytics/student-dashboard.jsp")) {
                    student.get(path, 404);
                }
                for (String path : List.of(NOTES, STEP + "status", STEP + "delete", PLAN + "generate", PLAN + "accept", PLAN + "cancel")) {
                    student.get(path, 405);
                }
                check(student.get("/student", 200).contains("1 of 1 published assignments"), "Scoped dashboard completion");
                check(!student.get("/student/progress", 200).contains("Explain candidate keys"), "Current overview excludes archive");
                var listing = student.get("/learning", 200);
                check(listing.contains("Learning History") && listing.contains("Explain candidate keys")
                        && listing.contains("Index design worksheet") && !listing.contains("Compare locking strategies"),
                        "Student receives current and historical assignments but no drafts");
                student.get(DETAIL + 2, 404);
                student.get(DETAIL + 4, 404);
                student.get(DETAIL + "1&progressId=3", 400);
                student.get(PROGRESS + "?assignmentId=1", 200);
                check(student.get(DETAIL + 1, 200).contains("The reservation example"), "Owner feedback shown");
                check(!taylor.get(DETAIL + 1, 200).contains("The reservation example"), "Other student feedback excluded");
                student.raw(NOTES, "progressId=1&notes=x", 403);
                student.post(NOTES, Map.of("_csrf", "invalid", "progressId", "1"), 403);
                student.post(NOTES, Map.of("progressId", "3", "notes", "Wrong record"), 403);
                student.post(PROGRESS, Map.of("progressId", "1", "action", "PAUSED"), 400);
                student.post(PROGRESS, Map.of("progressId", "1", "action", "COMPLETED", "completedAt", "2020-01-01"), 400);
                check(requests.get() == 0, "Page views never request suggestions");
                progress(student, lecturer, assistant);
                steps(student, taylor);
                planning(base, mode, requests, threads, student, assistant, lecturer, taylor);
                history(student, lecturer, assistant, admin, taylor);
            }
        } finally {
            server.stop();
            server.destroy();
        }
    }

    private static void progress(Browser student, Browser lecturer, Browser assistant) throws Exception {
        student.post(NOTES, Map.of("progressId", "1", "notes", PRIVATE), 303);
        student.post(PROGRESS, Map.of("progressId", "1", "action", "BLOCKED", "blockerReason", BLOCKER), 303);
        check(student.get(DETAIL + 1, 200).contains("Only me &lt;script&gt;private()&lt;/script&gt;"), "Escape private notes");
        for (var staff : List.of(lecturer, assistant)) {
            var report = staff.get("/assignments/progress?assignmentId=1", 200);
            check(report.contains("Teacher sees &lt;script&gt;blocker()&lt;/script&gt;") && !report.contains("Only me")
                    && !report.contains("Review entity relationships"), "Teaching report excludes private notes and steps");
        }
        student.post(PROGRESS, Map.of("progressId", "1", "action", "BLOCKED"), 303);
        check(student.get(DETAIL + 1, 200).contains("No reason provided."), "Blocker reason optional");
        student.post(PROGRESS, Map.of("progressId", "1", "action", "IN_PROGRESS"), 303);
        check(scalar("SELECT blocker_reason IS NULL AND completed_at IS NULL FROM ASSIGNMENT_PROGRESS WHERE assignment_progress_id=1") == 1,
                "Reopening and leaving BLOCKED clear the timestamps and reason");
    }

    private static void steps(Browser student, Browser taylor) throws Exception {
        student.get(STEP + "new?assignmentId=1", 200);
        var fields = Map.of("assignmentId", "1", "title", "Manual <step>", "description", "Drafting", "notes", "Private step",
                "start", "2027-04-01T09:00", "end", "2027-04-01T11:00");
        student.post(STEP + "new", with(fields, "end", "2027-04-01T08:00"), 400);
        student.post(STEP + "new", fields, 303);
        var id = Long.toString(scalar("SELECT MAX(learning_step_id) FROM LEARNING_STEP"));
        check(student.get(DETAIL + 1, 200).contains("Manual &lt;step&gt;"), "Step rendered as text");
        student.get(STEP + "edit?assignmentId=1&stepId=" + id, 200);
        taylor.get(STEP + "edit?assignmentId=1&stepId=" + id, 404);
        taylor.post(STEP + "delete", Map.of("assignmentId", "1", "stepId", id), 404);
        student.post(STEP + "edit", Map.of("assignmentId", "1", "stepId", id, "title", "Edited manual",
                "end", "2027-04-01T12:15", "notes", "Changed private note"), 303);
        check(scalar("SELECT COUNT(*) FROM LEARNING_STEP WHERE learning_step_id=" + id
                + " AND planned_start IS NULL AND planned_end = '2027-04-01 04:15:00' AND title='Edited manual'") == 1,
                "Edit preserves optional timestamps and normalizes the zone");
        for (String status : List.of("IN_PROGRESS", "BLOCKED", "COMPLETED", "IN_PROGRESS", "COMPLETED")) {
            student.post(STEP + "status", Map.of("assignmentId", "1", "stepId", id, "status", status), 303);
        }
        check(scalar("SELECT COUNT(*) FROM ASSIGNMENT_PROGRESS WHERE assignment_progress_id=1 AND status='IN_PROGRESS'") == 1,
                "Private step completion does not change formal progress");
        student.post(STEP + "delete", Map.of("assignmentId", "1", "stepId", id), 303);
        taylor.post(STEP + "delete", Map.of("assignmentId", "1", "stepId", "4"), 303);
        String completion = taylor.post(PROGRESS, Map.of("progressId", "4", "action", "COMPLETED"), 303);
        long completed = scalar("SELECT CAST(UNIX_TIMESTAMP(completed_at)*1000000 AS UNSIGNED) FROM ASSIGNMENT_PROGRESS WHERE assignment_progress_id=4");
        taylor.post(PROGRESS, Map.of("progressId", "4", "action", "COMPLETED"), 303);
        check(completion.endsWith("assignmentId=1&saved=true") && completed == scalar(
                "SELECT CAST(UNIX_TIMESTAMP(completed_at)*1000000 AS UNSIGNED) FROM ASSIGNMENT_PROGRESS WHERE assignment_progress_id=4"),
                "Direct and repeated completion preserve server time and use PRG");
    }

    private static void planning(String base, AtomicReference<String> mode, AtomicInteger requests,
                                 java.util.concurrent.ExecutorService threads, Browser student, Browser assistant,
                                 Browser lecturer, Browser taylor) throws Exception {
        var assignment = Map.of("assignmentId", "1");
        lecturer.post(PLAN + "generate", assignment, 403);
        assistant.post(PLAN + "generate", assignment, 409);
        student.post(PLAN + "generate", Map.of("assignmentId", "4"), 404);
        student.raw(PLAN + "generate", "assignmentId=1", 403);
        long baseline = scalar("SELECT COUNT(*) FROM LEARNING_STEP");
        check(student.post(PLAN + "generate", assignment, 502).contains("still add learning steps manually"), "Unconfigured AI shows a safe error");
        check(requests.get() == 0, "Authorization and configuration checks precede the provider");
        student.get(STEP + "new?assignmentId=1", 200);
        student.post(STEP + "new", Map.of("assignmentId", "1", "title", "Manual during outage"), 303);
        System.setProperty("studypal.ai.model", "local-deterministic");
        try (var reviewer = new Browser(base).login("demo.student"); var cancel = new Browser(base).login("demo.student")) {
            check(reviewer.post(PLAN + "generate", assignment, 303).endsWith("/learning/plan/review?assignmentId=1"), "Generation redirects to review");
            reviewer.post(PLAN + "generate", assignment, 429);
            String view = reviewer.get(PLAN + "review?assignmentId=1", 200);
            check(view.contains("&lt;script&gt;aiTitle()&lt;/script&gt;") && view.contains("&lt;/textarea&gt;&lt;script&gt;ai()"), "Escape both AI fields");
            check(scalar("SELECT COUNT(*) FROM LEARNING_STEP") == baseline + 1, "Generation does not persist steps");
            String token = reviewToken(view);
            var decision = Map.of("assignmentId", "1", "reviewToken", token, "select1", "true", "title1", "Edited accepted",
                    "description1", "Visible only to owner", "title2", "Unselected suggestion");
            assistant.post(PLAN + "accept", decision, 409);
            student.post(PLAN + "accept", decision, 409);
            reviewer.post(PLAN + "accept", with(decision, "title1", " "), 400);
            reviewer.post(PLAN + "accept", with(decision, "_csrf", "invalid"), 403);
            var first = threads.submit(() -> reviewer.status(PLAN + "accept", decision));
            var second = threads.submit(() -> reviewer.status(PLAN + "accept", decision));
            check(List.of(first.get(), second.get()).containsAll(List.of(303, 409)), "Concurrent confirmation consumes token once");
            check(scalar("SELECT COUNT(*) FROM LEARNING_STEP WHERE assignment_progress_id=1 AND title='Edited accepted'"
                    + " AND status='NOT_STARTED' AND planned_start IS NULL AND planned_end IS NULL") == 1, "Only selected edited step saved");
            check(scalar("SELECT COUNT(*) FROM LEARNING_STEP") == baseline + 2 && requests.get() == 1,
                    "Acceptance preserves manual steps and invokes no provider");
            cancel.post(PLAN + "generate", assignment, 303);
            String cancelToken = reviewToken(cancel.get(PLAN + "review?assignmentId=1", 200));
            cancel.post(PLAN + "cancel", Map.of("assignmentId", "1", "reviewToken", cancelToken), 303);
            cancel.post(PLAN + "accept", with(decision, "reviewToken", cancelToken), 409);
        }
        mode.set("failure");
        check(taylor.post(PLAN + "generate", assignment, 503).contains("temporarily unavailable"), "Provider outage remains safe");
        for (var result : Map.of("invalid", 502, "timeout", 504).entrySet()) {
            mode.set(result.getKey());
            try (var browser = new Browser(base).login("demo.student")) {
                check(browser.post(PLAN + "generate", assignment, result.getValue()).contains("temporarily unavailable"), "Provider failure remains safe");
            }
        }
        mode.set("valid");
        check(requests.get() == 5 && scalar("SELECT COUNT(*) FROM LEARNING_STEP") == baseline + 2,
                "Failed requests and cancelled review create nothing and are never retried");
        try (var reviewer = new Browser(base).login("demo.student")) {
            reviewer.post(PLAN + "generate", assignment, 303);
            var token = reviewToken(reviewer.get(PLAN + "review?assignmentId=1", 200));
            lecturer.post("/courses/membership", Map.of("courseId", "1", "studentId", "4", "action", "REMOVE"), 303);
            reviewer.post(PLAN + "accept", Map.of("assignmentId", "1", "reviewToken", token, "select1", "true",
                    "title1", "Do not save after removal"), 409);
            check(scalar("SELECT COUNT(*) FROM LEARNING_STEP") == baseline + 2, "Removal between generation and acceptance blocks writes");
        }
    }

    private static void history(Browser student, Browser lecturer, Browser assistant, Browser admin, Browser taylor) throws Exception {
        for (String id : List.of("1", "3", "5")) {
            var html = student.get(DETAIL + id, 200);
            check(html.contains("Read-only history") && !html.contains("Request AI Suggestions")
                    && !html.contains("Add Learning Step") && !html.contains("Save Notes"), "Historical views expose no mutation controls");
        }
        var former = student.get(DETAIL + 1, 200);
        check(former.contains("Edited accepted") && former.contains("Only me") && former.contains("The reservation example"),
                "Removed student retains private work and permitted feedback");
        check(assistant.get(DETAIL + 1, 200).contains("WITHDRAWN")
                && assistant.get("/assignments?courseId=1", 200).contains("Compare locking strategies"), "Dual role reaches distinct workspaces");
        student.post(NOTES, Map.of("progressId", "1", "notes", "read only"), 403);
        student.post(STEP + "delete", Map.of("assignmentId", "1", "stepId", "1"), 403);
        check(student.get("/student", 200).contains("No active courses."), "Inactive enrollment drops out of current metrics");
        taylor.post("/courses/membership", Map.of("courseId", "1", "action", "WITHDRAW"), 303);
        check(taylor.get(DETAIL + 1, 200).contains("WITHDRAWN"), "Voluntary withdrawal retains the record");
        admin.post("/admin/users/status", Map.of("userId", "4", "enabled", "false"), 303);
        student.get(DETAIL + 1, 403);
        student.get("/learning", 401);
    }

    private static void confirmNoAssignmentLock() throws Exception {
        try (var connection = DatabaseConfig.dataSource().getConnection(); var statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            try (var rows = statement.executeQuery("SELECT assignment_id FROM ASSIGNMENT WHERE assignment_id=1 FOR UPDATE NOWAIT")) {
                check(rows.next(), "Provider can independently lock the assignment during the HTTP exchange");
            } finally {
                connection.rollback();
            }
        }
    }

    private static long scalar(String query) throws Exception {
        try (var connection = DatabaseConfig.dataSource().getConnection(); var statement = connection.createStatement();
             var rows = statement.executeQuery(query)) {
            check(rows.next(), "Scalar fixture query");
            return rows.getLong(1);
        }
    }

    private static String reviewToken(String html) {
        var matcher = Pattern.compile("name=\"reviewToken\" value=\"([^\"]+)\"").matcher(html);
        check(matcher.find(), "Review token is rendered");
        return matcher.group(1);
    }

    private static Map<String, String> with(Map<String, String> fields, String name, String value) {
        var copy = new TreeMap<>(fields);
        copy.put(name, value);
        return copy;
    }

    private static final class Browser implements AutoCloseable {
        private final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        private final String base;
        private String csrf;

        Browser(String base) {
            this.base = base;
        }

        Browser login(String user) throws Exception {
            csrf = csrf(get("/login", 200));
            post("/login", Map.of("identifier", user, "password", "StudyPal-Demo-2026!", "returnTo", "/student"), 303);
            csrf = csrf(get("/account/profile", 200));
            return this;
        }

        String get(String path, int expected) throws Exception {
            return assertResponse(path, send(path, null), expected).body();
        }

        String post(String path, Map<String, String> fields, int expected) throws Exception {
            var response = assertResponse(path, send(path, encode(fields)), expected);
            return expected == 303 ? response.headers().firstValue("location").orElseThrow() : response.body();
        }

        int status(String path, Map<String, String> fields) throws Exception {
            return send(path, encode(fields)).statusCode();
        }

        void raw(String path, String body, int expected) throws Exception {
            assertResponse(path, send(path, body), expected);
        }

        private String encode(Map<String, String> fields) {
            return String.join("&", with(fields, "_csrf", fields.getOrDefault("_csrf", csrf)).entrySet().stream()
                    .map(field -> URLEncoder.encode(field.getKey(), StandardCharsets.UTF_8) + "="
                            + URLEncoder.encode(field.getValue(), StandardCharsets.UTF_8)).toList());
        }

        private HttpResponse<String> send(String path, String body) throws Exception {
            var request = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(25));
            if (body != null) {
                request.header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(body));
            }
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }

        private static HttpResponse<String> assertResponse(String path, HttpResponse<String> response, int expected) {
            check(response.statusCode() == expected, path + " returned " + response.statusCode() + ", expected " + expected);
            check(!response.body().contains(MOCK_KEY) && !response.body().contains("raw-provider-diagnostic")
                    && !response.body().contains("<script>ai()") && !response.body().contains("<script>private()")
                    && !response.body().contains("<script>blocker()"), "Responses protect credentials and escape untrusted text");
            return response;
        }

        @Override
        public void close() {
            client.close();
        }
    }
}

package com.studypal.web.bootstrap;

import com.studypal.infrastructure.config.DatabaseConfig;
import org.apache.catalina.startup.Tomcat;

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

import static com.studypal.web.bootstrap.WebHttpChecks.csrf;
import static com.studypal.web.bootstrap.WebInfrastructureChecks.check;

public final class AssignmentHttpChecks {
    private static final String CONTEXT = "/w04";
    private static final String ASSIGNMENTS = "/assignments";
    private static final String FEEDBACK = ASSIGNMENTS + "/feedback";
    private static final String PROGRESS = ASSIGNMENTS + "/progress";
    private static final String DETAIL = ASSIGNMENTS + "/detail";
    private static final String NEW = ASSIGNMENTS + "/new";

    public static void main(String[] args) throws Exception {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use a disposable schema with demo fixtures");
        seedEscapingFixtures();
        System.setProperty("studypal.web.allowLocalHttp", "true");
        var server = new Tomcat();
        var baseDir = Files.createTempDirectory("studypal-w04-tomcat-");
        Files.createDirectory(baseDir.resolve("webapps"));
        server.setBaseDir(baseDir.toString());
        server.setPort(0);
        var connector = server.getConnector();
        connector.setProperty("address", "127.0.0.1");
        var context = server.addWebapp(CONTEXT, Path.of("target/studypal.war").toAbsolutePath().toString());
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            server.start();
            check(context.getState().isAvailable(), "StudyPal WAR deployed");
            String base = "http://127.0.0.1:" + connector.getLocalPort() + CONTEXT;
            var lecturer = new Browser(client, base).login("demo.lecturer");
            var assistant = new Browser(client, base).login("demo.assistant");
            var student = new Browser(client, base).login("demo.student");
            var stranger = new Browser(client, base).login("demo.lecturer2");
            var admin = new Browser(client, base).login("demo.admin");
            dashboards(new Browser(client, base), lecturer, assistant, student, stranger, admin);
            security(new Browser(client, base), lecturer, student, stranger, admin);
            lifecycle(lecturer, assistant, student);
            feedback(lecturer, assistant, stranger, admin);
        } finally {
            server.stop();
            server.destroy();
        }
        System.out.println("AssignmentHttpChecks passed");
    }

    private static void dashboards(Browser anonymous, Browser lecturer, Browser assistant, Browser student,
                                   Browser otherLecturer, Browser admin) throws Exception {
        anonymous.get("/lecturer", 401);
        var denied = student.get("/lecturer", 403);
        check(denied.body().contains("ACCESS DENIED")
                        && denied.headers().firstValue("content-type").orElseThrow().startsWith("text/html"),
                "A browser gets the styled access-denied response at HTTP 403");
        admin.get("/lecturer", 403);
        lecturer.get("/admin", 403);
        for (String retired : List.of("/admin-overview.jsp", "/lecturer-home.jsp", "/states.jsp", "/admin/overview")) {
            lecturer.get(retired, 404);
        }

        String administration = admin.get("/admin", 200).body();
        check(administration.contains("System Metrics") && !administration.contains("System Overview")
                        && administration.contains("6 students / 2 lecturers / 1 admins")
                        && administration.contains("3 active") && administration.contains("1 archived")
                        && administration.contains("Enrollment Records</p><p class=\"stat-value accent\">9")
                        && administration.contains("Published Assignments</p><p class=\"stat-value\">3"),
                "Admin metrics distinguish published assignments and historical enrollment records");

        String teaching = lecturer.get("/lecturer", 200).body();
        check(teaching.contains("Design a library catalogue") && teaching.contains("Write reporting queries")
                        && teaching.contains("aria-valuenow=\"25\"") && teaching.contains("2026 AUTUMN")
                        && teaching.contains("Enrollments</p><p class=\"stat-value accent\">5")
                        && !teaching.contains("Index design worksheet") && !teaching.contains("Compare locking strategies"),
                "Lecturer dashboard uses current published work and formal progress");
        var empty = otherLecturer.get("/lecturer", 200).body();
        check(empty.contains("Data Quality Workshop") && empty.contains("No assignments published in active courses.")
                        && !empty.contains("Explain candidate keys"), "Empty course and archived history are distinct");

        admin.post("/admin/users/status", Map.of("userId", "4", "enabled", "false"), 303);
        check(lecturer.get("/lecturer", 200).body().contains("aria-valuenow=\"25\""),
                "Disabling a student does not change their active enrollment or completed progress");
        check(admin.get("/admin", 200).body().contains("2 disabled"), "Admin metrics reflect disabled accounts");
        admin.post("/admin/users/status", Map.of("userId", "4", "enabled", "true"), 303);

        String workspace = assistant.get(ASSIGNMENTS + "?courseId=1", 200).body();
        check(workspace.contains("href=\"" + CONTEXT + "/student\"")
                        && workspace.contains("href=\"" + CONTEXT + "/assignments?courseId=1\""),
                "Assistant sidebar connects the course teaching workspace and student dashboard");
        assistant.get("/student", 200);
        check(!student.get("/account/profile?saved=true", 200).body().contains("Changes saved."),
                "A query parameter alone cannot produce a success notification");
    }

    private static void security(Browser anonymous, Browser lecturer, Browser student, Browser stranger, Browser admin)
            throws Exception {
        anonymous.get(ASSIGNMENTS, 401);
        for (String path : List.of("/main-tasks.jsp", "/lecturer-task-detail.jsp", "/sub-tasks.jsp",
                "/WEB-INF/jsp/main-task-list.jsp", "/WEB-INF/views/assignment/detail.jsp")) {
            anonymous.get(path, 404);
            lecturer.get(path, 404);
        }
        for (String path : List.of("/publish", "/cancel", "/delete", "/feedback/delete")) {
            lecturer.get(ASSIGNMENTS + path, 405);
        }
        lecturer.get(DETAIL + "?assignmentId=1&assignmentId=2", 400);
        lecturer.get(DETAIL + "?assignmentId=9223372036854775808", 400);
        lecturer.get(DETAIL + "?assignmentId=2147483647", 404);
        stranger.get(ASSIGNMENTS + "?courseId=1", 404);
        stranger.get(PROGRESS + "?assignmentId=1", 403);
        student.get(PROGRESS + "?assignmentId=1", 403);
        admin.get(ASSIGNMENTS + "?courseId=1", 403);
        admin.get(FEEDBACK + "?progressId=3", 403);
        lecturer.post(PROGRESS, Map.of("assignmentId", "1", "progressId", "3", "status", "COMPLETED"), 405);
        lecturer.post(ASSIGNMENTS + "/progress/update", Map.of("progressId", "3", "status", "COMPLETED"), 404);
        lecturer.post(ASSIGNMENTS + "/shared-templates", Map.of("assignmentId", "1"), 404);
        lecturer.send(NEW, encode(fields("courseId", "1", "No token", "2028-01-01T08:00")), 403);
        lecturer.post(NEW, with(fields("courseId", "1", "Bad token", "2028-01-01T08:00"), "_csrf", "invalid"), 403);
        lecturer.post(NEW + "?courseId=1", fields("courseId", "1", "Query fields", "2028-01-01T08:00"), 400);
        lecturer.post(NEW, with(fields("courseId", "1", "Forged author", "2028-01-01T08:00"), "creatorId", "8"), 400);
        var headers = lecturer.get(PROGRESS + "?assignmentId=1", 200).headers();
        check(headers.firstValue("content-security-policy").orElseThrow().contains("script-src"),
                "Protected teaching response retains CSP");
    }

    private static void lifecycle(Browser lecturer, Browser assistant, Browser student) throws Exception {
        lecturer.get(ASSIGNMENTS, 200);
        var lists = assistant.get(ASSIGNMENTS + "?courseId=1", 200).body();
        check(lists.contains("Teaching Assistant") && lists.contains("Compare locking strategies"),
                "Assistant can find assignments and their own draft");
        String studentList = student.get(ASSIGNMENTS + "?courseId=1", 200).body();
        check(studentList.contains("Design a library catalogue") && !studentList.contains("Compare locking strategies")
                && !studentList.contains("Create Draft"), "Student listing excludes drafts and teaching actions");
        student.get(DETAIL + "?assignmentId=2", 404);
        var own = student.get(DETAIL + "?assignmentId=1", 200).body();
        check(own.contains("The reservation example") && !own.contains("Start by modelling ISBN")
                && !own.contains("Add Feedback"), "Student can read only their own teaching feedback");
        student.post(NEW, fields("courseId", "1", "Not teaching", "2028-01-01T08:00"), 403);
        check(lecturer.get(NEW + "?courseId=1", 200).body().contains("Asia/Singapore"), "Deadline zone is explicit");
        lecturer.post(NEW, fields("courseId", "1", "Bad time", "2028-01-01T08:00Z"), 400);
        String lecturerDraft = created(lecturer, "Lecturer draft", "2028-01-01T08:00");
        String assistantDraft = created(assistant, "Assistant <b>draft</b>", "2028-01-01T08:00");
        check(countProgress(assistantDraft) == 0 && countProgress(lecturerDraft) == 0, "Drafts initialize no progress");
        String assistantDetail = assistant.get(DETAIL + "?assignmentId=" + assistantDraft, 200).body();
        check(assistantDetail.contains("Assistant &lt;b&gt;draft&lt;/b&gt;")
                && assistantDetail.contains("学习 &lt;script&gt;probe()&lt;/script&gt;")
                && assistantDetail.contains("Drew Wong") && !assistantDetail.contains("Publish Assignment"),
                "Draft title and description are escaped and creator and actions are scoped");
        assistant.get(ASSIGNMENTS + "/edit?assignmentId=" + assistantDraft, 200);
        assistant.post(ASSIGNMENTS + "/edit", fields("assignmentId", assistantDraft, "Assistant revised", ""), 303);
        assistant.post(ASSIGNMENTS + "/edit", fields("assignmentId", lecturerDraft, "Other author", ""), 404);
        assistant.post(ASSIGNMENTS + "/delete", Map.of("assignmentId", lecturerDraft), 404);
        lecturer.post(ASSIGNMENTS + "/edit", fields("assignmentId", assistantDraft, "Lecturer revised", ""), 303);
        assistant.post(ASSIGNMENTS + "/publish", Map.of("assignmentId", assistantDraft), 403);
        lecturer.post("/courses/membership", Map.of("courseId", "1", "studentId", "9", "action", "REINSTATE"), 303);
        lecturer.post(ASSIGNMENTS + "/publish", Map.of("assignmentId", assistantDraft), 303);
        check(countProgress(assistantDraft) == 5, "Publication includes the disabled student with active enrollment");
        student.get(DETAIL + "?assignmentId=" + assistantDraft, 200);
        assistant.post(ASSIGNMENTS + "/revise", fields("assignmentId", assistantDraft, "Forbidden", ""), 403);
        assistant.post(ASSIGNMENTS + "/cancel", Map.of("assignmentId", assistantDraft), 403);
        lecturer.post(ASSIGNMENTS + "/delete", Map.of("assignmentId", assistantDraft), 409);
        lecturer.get(ASSIGNMENTS + "/revise?assignmentId=" + assistantDraft, 200);
        lecturer.post(ASSIGNMENTS + "/revise", fields("assignmentId", assistantDraft, "Unchanged deadline", ""), 303);
        lecturer.post(ASSIGNMENTS + "/revise", fields("assignmentId", assistantDraft, "Extended", "2028-02-01T08:00"), 303);
        lecturer.post(ASSIGNMENTS + "/revise", fields("assignmentId", assistantDraft, "Shortened", "2028-01-01T08:00"), 400);
        check(lecturer.get(DETAIL + "?assignmentId=" + assistantDraft, 200).body().contains("2028-02-01 08:00:00+08:00"),
                "Extension persists and the earlier deadline is rejected");
        lecturer.post(ASSIGNMENTS + "/cancel", Map.of("assignmentId", assistantDraft), 303);
        lecturer.post(ASSIGNMENTS + "/publish", Map.of("assignmentId", assistantDraft), 409);
        lecturer.post(ASSIGNMENTS + "/revise", fields("assignmentId", assistantDraft, "Cancelled", ""), 409);
        var cancelled = lecturer.get(PROGRESS + "?assignmentId=" + assistantDraft, 200).body();
        check(cancelled.contains("Progress History") && !cancelled.contains("Completion Rate")
                && cancelled.contains("Blair Goh") && countProgress(assistantDraft) == 5,
                "Cancelled records remain readable and have no current statistics");
        String deletable = created(assistant, "Delete this draft", "2028-01-01T08:00");
        assistant.post(ASSIGNMENTS + "/delete", Map.of("assignmentId", deletable), 303);
        lecturer.get(DETAIL + "?assignmentId=" + deletable, 404);
        lecturer.post(ASSIGNMENTS + "/delete", Map.of("assignmentId", lecturerDraft), 303);
        lecturer.get(DETAIL + "?assignmentId=" + lecturerDraft, 404);
    }

    private static void feedback(Browser lecturer, Browser assistant, Browser successor, Browser admin)
            throws Exception {
        String report = lecturer.get(PROGRESS + "?assignmentId=1", 200).body();
        check(report.contains("Sam &lt;b&gt;Lee&lt;/b&gt;") && report.contains("Need &lt;script&gt;block()&lt;/script&gt;")
                && report.contains("COMPLETED") && report.contains("BLOCKED") && report.contains("IN PROGRESS")
                && report.contains("NOT STARTED") && report.contains("On time"), "Roster escapes names and blockers");
        check(!assistant.get(PROGRESS + "?assignmentId=1", 200).body().contains("Progress History"),
                "Assistant has no inactive enrollment history");
        check(lecturer.get(PROGRESS + "?assignmentId=3", 200).body().contains("Overdue"),
                "Overdue is rendered separately on older records");
        for (String id : List.of("1", "2", "3", "4")) {
            assistant.post(FEEDBACK, Map.of("progressId", id, "content", "Assistant feedback for " + id), 303);
        }
        lecturer.post(FEEDBACK, Map.of("progressId", "3", "content", "学习 <script>feedback()</script>"), 303);
        lecturer.post(FEEDBACK, Map.of("progressId", "3", "authorId", "8", "content", "Forged"), 400);
        String visible = lecturer.get(FEEDBACK + "?progressId=3", 200).body();
        check(visible.contains("学习 &lt;script&gt;feedback()&lt;/script&gt;")
                && visible.contains("Read-only") && visible.contains("&middot; Edited"),
                "Use escaped feedback and show the author controls correctly");
        assistant.get(FEEDBACK + "/edit?progressId=3&feedbackId=1", 200);
        lecturer.get(FEEDBACK + "/edit?progressId=3&feedbackId=1", 403);
        assistant.get(FEEDBACK + "/edit?progressId=4&feedbackId=1", 404);
        assistant.post(FEEDBACK + "/edit", Map.of("progressId", "4", "feedbackId", "1", "content", "Tampered"), 404);
        lecturer.post(FEEDBACK + "/delete", Map.of("progressId", "3", "feedbackId", "1"), 403);
        assistant.post(FEEDBACK + "/edit", Map.of("progressId", "3", "feedbackId", "1", "content", "Revised"), 303);
        check(lecturer.get(FEEDBACK + "?progressId=3", 200).body().contains("Revised"), "Revision reaches the view");
        assistant.post(FEEDBACK + "/delete", Map.of("progressId", "3", "feedbackId", "1"), 303);
        check(!lecturer.get(FEEDBACK + "?progressId=3", 200).body().contains("Revised"), "Author deletion reaches the view");
        check(scalar("SELECT COUNT(*) FROM ASSIGNMENT_PROGRESS WHERE assignment_progress_id = 3 AND status = 'BLOCKED'") == 1
                && scalar("SELECT COUNT(*) FROM LEARNING_STEP WHERE assignment_progress_id = 3") == 1,
                "Feedback does not change progress or private learning");
        for (String id : List.of("5", "7")) {
            check(lecturer.get(FEEDBACK + "?progressId=" + id, 200).body().contains("Feedback History"),
                    "Lecturer can read withdrawn or cancelled history");
            assistant.get(FEEDBACK + "?progressId=" + id, 403);
        }
        check(successor.get(FEEDBACK + "?progressId=14", 200).body().contains("candidate-key explanation"),
                "Archived course retains lecturer feedback");
        successor.post(FEEDBACK + "/delete", Map.of("progressId", "14", "feedbackId", "4"), 409);
        successor.post(NEW, fields("courseId", "3", "Archived", "2028-01-01T08:00"), 409);
        lecturer.post("/courses/membership", Map.of("courseId", "1", "studentId", "8", "action", "REVOKE"), 303);
        assistant.get(FEEDBACK + "?progressId=3", 403);
        assistant.post(NEW, fields("courseId", "1", "Revoked", "2028-01-01T08:00"), 403);
        admin.post("/courses/transfer", Map.of("courseId", "1", "lecturerId", "3"), 303);
        check(!lecturer.get("/lecturer", 200).body().contains("Design a library catalogue")
                        && successor.get("/lecturer", 200).body().contains("Design a library catalogue"),
                "Reassignment moves published work between dashboards without changing the assignment author");
        lecturer.get(FEEDBACK + "?progressId=3", 403);
        lecturer.post(FEEDBACK + "/edit", Map.of("progressId", "3", "feedbackId", "2", "content", "Former"), 403);
        String inherited = successor.get(FEEDBACK + "?progressId=3", 200).body();
        check(inherited.contains("State whether the edition") && !inherited.contains("Delete Feedback"),
                "Reassignment preserves content and original authorship");
        admin.post("/admin/users/status", Map.of("userId", "8", "enabled", "false"), 303);
        assistant.get(ASSIGNMENTS, 403);
        assistant.get(ASSIGNMENTS, 401);
    }

    private static void seedEscapingFixtures() throws Exception {
        try (var connection = DatabaseConfig.dataSource().getConnection(); var stmt = connection.createStatement()) {
            stmt.executeUpdate("UPDATE USER_ACCOUNT SET full_name = 'Sam <b>Lee</b>' WHERE user_id = 6");
            stmt.executeUpdate("UPDATE ASSIGNMENT_PROGRESS SET blocker_reason = 'Need <script>block()</script>'"
                    + " WHERE assignment_progress_id = 3");
        }
    }

    private static String created(Browser browser, String title, String deadline) throws Exception {
        var response = browser.post(NEW, fields("courseId", "1", title, deadline), 303);
        String path = response.headers().firstValue("location").orElseThrow();
        check(path.matches(CONTEXT + DETAIL + "\\?assignmentId=[0-9]+&saved=true"), "303 points to the assignment GET");
        return path.substring(path.indexOf('=') + 1, path.indexOf('&'));
    }

    private static long countProgress(String id) throws Exception {
        return scalar("SELECT COUNT(*) FROM ASSIGNMENT_PROGRESS WHERE assignment_id = " + Long.parseLong(id));
    }

    private static long scalar(String sql) throws Exception {
        try (var connection = DatabaseConfig.dataSource().getConnection(); var stmt = connection.createStatement();
             var rows = stmt.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        }
    }

    private static Map<String, String> fields(String idName, String id, String title, String deadline) {
        return Map.of(idName, id, "title", title, "deadline", deadline, "importance", "VERY_HIGH",
                "description", "学习 <script>probe()</script>");
    }

    private static Map<String, String> with(Map<String, String> fields, String key, String value) {
        var changed = new TreeMap<>(fields);
        changed.put(key, value);
        return changed;
    }

    private static String encode(Map<String, String> fields) {
        return String.join("&", fields.entrySet().stream().map(field -> URLEncoder.encode(field.getKey(), StandardCharsets.UTF_8)
                + "=" + URLEncoder.encode(field.getValue(), StandardCharsets.UTF_8)).toList());
    }

    private static final class Browser {
        private final HttpClient client;
        private final String base;
        private String cookie;
        private String token;

        Browser(HttpClient client, String base) {
            this.client = client;
            this.base = base;
        }

        Browser login(String identifier) throws Exception {
            token = csrf(get("/login", 200).body());
            post("/login", Map.of("identifier", identifier, "password", "StudyPal-Demo-2026!"), 303);
            token = csrf(get("/account/profile", 200).body());
            return this;
        }

        HttpResponse<String> get(String path, int expected) throws Exception {
            return send(path, null, expected);
        }

        HttpResponse<String> post(String path, Map<String, String> fields, int expected) throws Exception {
            return send(path, encode(with(fields, "_csrf", fields.getOrDefault("_csrf", token))), expected);
        }

        HttpResponse<String> send(String path, String body, int expected) throws Exception {
            var request = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(25))
                    .header("Accept", "text/html");
            if (cookie != null) {
                request.header("Cookie", cookie);
            }
            if (body != null) {
                request.header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(body));
            }
            var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            check(response.statusCode() == expected,
                    path + " returned " + response.statusCode() + ", expected " + expected);
            response.headers().firstValue("set-cookie").ifPresent(value -> cookie = value.split(";", 2)[0]);
            String html = response.body();
            check(!html.contains("$argon2id") && !html.contains("Rechecked the reservation constraint")
                    && !html.contains("Review entity relationships") && !html.contains("Ask how copies differ")
                    && !html.contains("java.sql.") && !html.contains("<script>probe()")
                    && !html.contains("<script>block()") && !html.contains("<script>feedback()"),
                    "Response excludes sensitive, private, and executable content");
            return response;
        }
    }
}

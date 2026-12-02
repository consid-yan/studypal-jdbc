package com.studypal.web.bootstrap;

import org.apache.catalina.startup.Tomcat;

import java.io.IOException;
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
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import static com.studypal.web.bootstrap.WebHttpChecks.csrf;
import static com.studypal.web.bootstrap.WebInfrastructureChecks.check;

public final class CourseHttpChecks {
    private static final String CONTEXT = "/w03";
    private static final String COURSE = "/courses";
    private static final String MEMBER = COURSE + "/membership";
    private static final String INVITATION = COURSE + "/invitation";
    private static final Pattern CURRENT_CODE = Pattern.compile("<code id=\"current-invitation\">([A-Za-z0-9_-]+)</code>");

    public static void main(String[] args) throws Exception {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use a disposable schema with demo fixtures");
        System.setProperty("studypal.web.allowLocalHttp", "true");
        Logger.getLogger("org.apache.tomcat.util.http.Parameters").setLevel(Level.WARNING);
        var server = new Tomcat();
        server.setBaseDir(Files.createTempDirectory("studypal-w03-tomcat-").toString());
        server.setPort(0);
        var connector = server.getConnector();
        connector.setProperty("address", "127.0.0.1");
        var context = server.addWebapp(CONTEXT, Path.of("target/studypal.war").toAbsolutePath().toString());
        ClassLoader loader;
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            server.start();
            check(context.getState().isAvailable(), "StudyPal WAR deployed");
            loader = context.getLoader().getClassLoader();
            run(client, "http://127.0.0.1:" + connector.getLocalPort() + CONTEXT);
            check(connectorThread(loader), "Real WAR starts its own Connector/J cleanup thread");
        } finally {
            server.stop();
            server.destroy();
        }
        for (int i = 0; i < 20 && connectorThread(loader); i++) {
            Thread.sleep(50);
        }
        check(!connectorThread(loader), "WAR-owned Connector/J cleanup thread stops");
        System.out.println("CourseHttpChecks passed");
    }

    private static boolean connectorThread(ClassLoader owner) {
        return Thread.getAllStackTraces().keySet().stream().anyMatch(thread ->
                thread.getName().equals("mysql-cj-abandoned-connection-cleanup") && thread.getContextClassLoader() == owner);
    }

    private static void run(HttpClient client, String base) throws Exception {
        var anonymous = new Browser(client, base);
        anonymous.get(COURSE, 401);
        for (String path : List.of("/admin-courses.jsp", "/lecturer-courses.jsp", "/student-courses.jsp",
                "/WEB-INF/jsp/course-list.jsp", "/WEB-INF/views/course/detail.jsp")) {
            anonymous.get(path, 404);
        }

        var admin = new Browser(client, base).login("demo.admin");
        var lecturer = new Browser(client, base).login("demo.lecturer");
        var successor = new Browser(client, base).login("demo.lecturer2");
        var student = new Browser(client, base).login("demo.student");
        var assistant = new Browser(client, base).login("demo.assistant");
        check(!admin.get(COURSE + "?q=DB201", 200).body().contains("DbLab-2026"), "No invitations in listings");
        check(lecturer.get(COURSE + "?q=DB201", 200).body().contains("courseId=2"), "Duplicate code is navigable by ID");
        student.get(COURSE + "/detail?courseId=2", 404);
        student.get(COURSE + "/detail?courseId=3", 200);
        student.get(COURSE + "/detail?courseId=2147483647", 404);
        student.get(COURSE + "/detail?courseId=9223372036854775808", 400);
        student.get(COURSE + "/detail?courseId=1&courseId=2", 400);
        student.get(COURSE + "/membership?action=JOIN", 405);
        student.get(COURSE + "/archive?courseId=1", 405);
        student.get(COURSE + "/new", 403);
        admin.get(COURSE + "/new", 200);
        lecturer.get(COURSE + "/new", 200);
        admin.get(COURSE + "/detail?courseId=1", 200);
        check(student.get(COURSE + "?participation=ENROLLED", 200).body().contains("Archived"),
                "Student list retains the archived section");

        var fields = Map.of("courseName", "W03 <b>course</b>", "courseCode", "DB201", "academicYear", "2026",
                "term", "SPRING", "description", "Unicode 学习 <script>untrusted()</script>");
        student.post(COURSE + "/new", fields, 403);
        lecturer.post(COURSE + "/new", merge(fields, "lecturerId", "3"), 403);
        lecturer.post(COURSE + "/new", fields, 303);
        var created = admin.post(COURSE + "/new", merge(fields, "lecturerId", "2"), 303);
        String detail = header(created, "location").substring(CONTEXT.length());
        String id = detail.replaceAll(".*courseId=(\\d+).*", "$1");
        String initial = lecturer.get(detail, 200).body();
        check(initial.contains("W03 &lt;b&gt;course&lt;/b&gt;")
                && initial.contains("学习 &lt;script&gt;untrusted()&lt;/script&gt;")
                && !initial.contains("<script>untrusted()"), "Details escape descriptions and names");
        check(initial.contains(" &middot; ") && !initial.contains("Â·"), "Course separators render correctly");
        lecturer.get(COURSE + "/edit?courseId=" + id, 200);
        lecturer.post(COURSE + "/edit", Map.of("courseId", id, "courseName", "Edited W03", "term", "AUTUMN",
                "academicYear", "2027", "courseCode", "FORGED", "lecturerId", "3"), 303);
        check(lecturer.get(detail, 200).body().contains("DB201"), "Editing preserves the immutable course code");

        String invitation = INVITATION + "?courseId=" + id;
        admin.get(invitation, 403);
        student.get(invitation, 403);
        lecturer.postWithoutToken(INVITATION, Map.of("courseId", id, "action", "GENERATE"), 403);
        lecturer.post(INVITATION, Map.of("courseId", id, "action", "GENERATE", "_csrf", "invalid"), 403);
        lecturer.post(INVITATION, Map.of("courseId", id, "action", "GENERATE"), 303);
        String first = code(lecturer.get(invitation, 200).body());
        lecturer.post(INVITATION, Map.of("courseId", id, "action", "REPLACE", "expiresAt", "2000-01-01T00:00:00"),
                303);
        String expiredPage = lecturer.get(invitation, 200).body();
        String expired = code(expiredPage);
        check(expiredPage.contains("2000-01-01 00:00:00 +08:00"), "Expiration is explicit and rendered in the same zone");
        join(student, first, 404);
        join(student, expired, 404);
        lecturer.post(INVITATION, Map.of("courseId", id, "action", "REVOKE"), 303);
        check(!CURRENT_CODE.matcher(lecturer.get(invitation, 200).body()).find(), "Revocation clears current code");
        join(student, expired, 404);
        lecturer.post(INVITATION, Map.of("courseId", id, "action", "GENERATE"), 303);
        String live = code(lecturer.get(invitation, 200).body());
        String wrongCase = live.chars().anyMatch(Character::isUpperCase) ? live.toLowerCase(java.util.Locale.ROOT)
                : live.toUpperCase(java.util.Locale.ROOT);
        check(!live.equals(wrongCase), "Generated fixture code has a case-sensitive character");
        join(student, wrongCase, 404);
        var tampered = student.post(MEMBER, Map.of("action", "JOIN", "invitationCode", live,
                "courseId", "1", "studentId", "5"), 303);
        check(header(tampered, "location").contains("courseId=" + id),
                "Join uses the invitation's course instance and the authenticated student");
        join(student, live, 409);
        member(student, "WITHDRAW", id, null, 303);
        check(student.get(COURSE + "?participation=HISTORY", 200).body().contains("WITHDRAWN"), "Withdrawal history");
        join(student, live, 303);
        member(student, "REMOVE", id, "4", 403);
        member(admin, "REMOVE", id, "4", 303);
        join(student, live, 409);
        member(lecturer, "REINSTATE", id, "4", 303);
        member(lecturer, "APPOINT", id, "4", 409);
        member(lecturer, "APPOINT", id, "9", 403);
        member(student, "WITHDRAW", id, null, 303);

        String picking = lecturer.get(COURSE + "/assistants?courseId=" + id + "&q=Casey", 200).body();
        check(picking.contains("Casey Ng") && !picking.contains("casey@studypal.test"),
                "Candidate projection keeps only display name and ID");
        admin.get(COURSE + "/assistants?courseId=" + id, 403);
        member(lecturer, "APPOINT", id, "4", 303);
        check(student.get(COURSE + "/members?courseId=" + id, 200).body().contains("Active Students"),
                "Appointed assistant can see an active roster");
        student.get(COURSE + "/members?courseId=" + id + "&group=ASSISTANTS", 403);
        student.get(INVITATION + "?courseId=" + id, 403);
        join(student, live, 409);
        member(lecturer, "REVOKE", id, "4", 303);
        student.get(COURSE + "/members?courseId=" + id, 403);
        student.get(detail, 200);
        var originalRoster = assistant.get(COURSE + "/members?courseId=1", 200).body();
        check(!originalRoster.contains("Blair Goh") && !originalRoster.contains("Account DISABLED"),
                "Assistant roster excludes historical and account data");
        member(admin, "REINSTATE", "1", "9", 303);
        String reinstated = admin.get(COURSE + "/members?courseId=1", 200).body();
        check(reinstated.contains("Blair Goh") && reinstated.contains("Account DISABLED"),
                "Reinstatement preserves the disabled account state");

        admin.get(COURSE + "/transfer?courseId=" + id, 200);
        admin.post(COURSE + "/transfer", Map.of("courseId", id, "lecturerId", "4"), 403);
        admin.post(COURSE + "/transfer", Map.of("courseId", id, "lecturerId", "3"), 303);
        lecturer.get(detail, 404);
        lecturer.get(invitation, 403);
        successor.get(detail, 200);
        admin.post(COURSE + "/archive", Map.of("courseId", id), 403);
        successor.post(COURSE + "/archive", Map.of("courseId", id), 303);
        check(student.get(detail, 200).body().contains("Read-only"), "Archived course remains visible to past enrollee");
        join(student, live, 404);
        successor.post(INVITATION, Map.of("courseId", id, "action", "GENERATE"), 409);
        member(successor, "APPOINT", id, "5", 409);
        admin.post(COURSE + "/transfer", Map.of("courseId", id, "lecturerId", "2"), 409);
        admin.post(COURSE + "/edit", Map.of("courseId", id, "courseName", "Forbidden edit",
                "academicYear", "2027", "term", "SPRING"), 409);
        admin.post("/admin/users/status", Map.of("userId", "4", "enabled", "false"), 303);
        student.get(COURSE, 403);
        admin.post("/admin/users/status", Map.of("userId", "4", "enabled", "true"), 303);
        student.get(COURSE, 401);
    }

    private static void member(Browser browser, String action, String course, String user, int status)
            throws Exception {
        var fields = new TreeMap<>(Map.of("courseId", course, "action", action));
        if (user != null) {
            fields.put("studentId", user);
        }
        browser.post(MEMBER, fields, status);
    }

    private static HttpResponse<String> join(Browser browser, String code, int status) throws Exception {
        var response = browser.post(MEMBER, Map.of("action", "JOIN", "invitationCode", code), status);
        check(!response.body().contains(code) && !header(response, "location").contains(code),
                "Join never echoes an invitation");
        return response;
    }

    private static Map<String, String> merge(Map<String, String> fields, String name, String value) {
        var result = new TreeMap<>(fields);
        result.put(name, value);
        return result;
    }

    private static String code(String page) {
        var match = CURRENT_CODE.matcher(page);
        check(match.find(), "Authorized lecturer sees the current code");
        return match.group(1);
    }

    private static String header(HttpResponse<String> response, String name) {
        return response.headers().firstValue(name).orElse("");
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

        Browser login(String account) throws Exception {
            token = csrf(get("/login", 200).body());
            post("/login", Map.of("identifier", account, "password", "StudyPal-Demo-2026!"), 303);
            token = csrf(get(COURSE, 200).body());
            return this;
        }

        HttpResponse<String> get(String path, int status) throws IOException, InterruptedException {
            return send(path, null, status);
        }

        HttpResponse<String> post(String path, Map<String, String> fields, int status)
                throws IOException, InterruptedException {
            var params = new TreeMap<>(fields);
            params.putIfAbsent("_csrf", token);
            return postWithoutToken(path, params, status);
        }

        HttpResponse<String> postWithoutToken(String path, Map<String, String> fields, int status)
                throws IOException, InterruptedException {
            String body = String.join("&", fields.entrySet().stream()
                    .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue())).toList());
            return send(path, body, status);
        }

        private HttpResponse<String> send(String path, String body, int status) throws IOException, InterruptedException {
            var request = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(25));
            if (cookie != null) {
                request.header("Cookie", cookie);
            }
            if (body != null) {
                request.header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(body));
            }
            var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            check(response.statusCode() == status, path + " expected " + status + " got " + response.statusCode());
            response.headers().firstValue("set-cookie").ifPresent(value -> cookie = value.split(";", 2)[0]);
            check(!response.body().contains("$argon2id")
                    && !response.body().contains("Rechecked the reservation constraint")
                    && !response.body().contains("Review entity relationships"), "No sensitive or private information");
            return response;
        }

        private static String encode(String value) {
            return URLEncoder.encode(value, StandardCharsets.UTF_8);
        }
    }
}

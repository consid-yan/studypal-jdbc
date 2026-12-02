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
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import static com.studypal.web.bootstrap.WebHttpChecks.csrf;
import static com.studypal.web.bootstrap.WebInfrastructureChecks.check;

public final class AccountWebChecks {
    private static final String DEMO_PASSWORD = "StudyPal-Demo-2026!";
    private static final String INITIAL = "w02-synthetic-initial-secret";
    private static final String NEW_PASSWORD = "w02-synthetic-changed-secret";
    private static final String WRONG_PASSWORD = "w02-synthetic-incorrect-secret";
    private static final String CONTEXT = "/w02";

    public static void main(String[] args) throws Exception {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use a disposable schema with demo fixtures");
        System.setProperty("studypal.web.allowLocalHttp", "true");
        Logger.getLogger("org.apache.tomcat.util.http.Parameters").setLevel(Level.WARNING);
        var server = new Tomcat();
        server.setBaseDir(Files.createTempDirectory("studypal-w02-tomcat-").toString());
        server.setPort(0);
        var connector = server.getConnector();
        connector.setProperty("address", "127.0.0.1");
        var context = server.addWebapp(CONTEXT, Path.of("target/studypal.war").toAbsolutePath().toString());
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            server.start();
            check(context.getState().isAvailable(), "StudyPal WAR deployed");
            var base = URI.create("http://127.0.0.1:" + connector.getLocalPort() + CONTEXT);
            run(client, base);
        } finally {
            server.stop();
            server.destroy();
        }
        System.out.println("AccountWebChecks passed");
    }

    private static void run(HttpClient client, URI base) throws Exception {
        var anonymous = new Browser(client, base);
        var landing = anonymous.get("/", 200);
        check(landing.body().contains(CONTEXT + "/login"), "Landing links to production sign-in");
        for (String retired : List.of("/auth.jsp", "/register", "/admin/users/reset-password",
                "/admin-users.jsp", "/admin-home.jsp", "/WEB-INF/views/account/login.jsp", "/admin-courses.jsp")) {
            anonymous.get(retired, 404);
            anonymous.post(retired, Map.of("action", "register"), 404);
        }
        anonymous.get("/admin/users", 401);
        anonymous.post("/login", Map.of("identifier", "demo.admin", "password", DEMO_PASSWORD), 403);
        var loginView = anonymous.get("/login?returnTo=%2F%2Fexample.invalid%2F", 200);
        check(!loginView.body().contains("example.invalid"), "Unsafe return path is absent from the login form");
        String token = csrf(loginView.body());
        anonymous.post("/login", Map.of("_csrf", token, "action", "register", "identifier", "demo.student",
                "password", DEMO_PASSWORD), 400);
        String failure = anonymous.loginFailed(token, "demo.student", WRONG_PASSWORD);
        check(failure.equals(anonymous.loginFailed(token, "unknown.person", DEMO_PASSWORD))
                && failure.equals(anonymous.loginFailed(token, "demo.disabled", DEMO_PASSWORD)),
                "Credential failures produce identical generic form responses");

        var student = new Browser(client, base);
        var studentLogin = student.get("/login", 200);
        String preLoginCookie = student.cookie;
        String preLoginToken = csrf(studentLogin.body());
        var redirect = student.post("/login", Map.of("_csrf", preLoginToken,
                "identifier", "demo.student", "password", DEMO_PASSWORD, "returnTo", "//example.invalid"), 303);
        check(location(redirect).equals(CONTEXT + "/account/profile") && !preLoginCookie.equals(student.cookie),
                "Successful login rotates cookie and refuses an external redirect");
        student.get("/admin", 403);
        student.get("/admin/users", 403);
        student.get("/admin/majors", 403);
        var profile = student.get("/account/profile", 200);
        check(profile.body().contains("Casey Ng") && profile.body().contains("Student Number")
                && profile.body().contains("Profile Summary"), "Personal profile renders institutional details");
        String studentToken = csrf(profile.body());
        check(!studentToken.equals(preLoginToken), "Authentication replaces the anonymous CSRF token");
        student.post("/account/profile", Map.of("_csrf", preLoginToken, "email", "x@y.test"), 403);
        student.post("/admin/majors", Map.of("_csrf", studentToken, "action", "CREATE", "name", "Unauthorized"), 403);
        student.post("/admin/users/new", Map.of("_csrf", studentToken, "newRole", "ADMIN", "username", "forged",
                "email", "forged@example.test", "fullName", "Forged", "adminNo", "999",
                "password", INITIAL, "department", "Security"), 403);
        var previousSession = new Browser(client, base);
        previousSession.login("demo.student", DEMO_PASSWORD, null);
        String previousToken = csrf(previousSession.get("/account/profile", 200).body());
        personal(student, studentToken);
        previousSession.post("/account/password", Map.of("_csrf", previousToken, "currentPassword", NEW_PASSWORD,
                "newPassword", INITIAL, "confirmPassword", INITIAL), 401);
        previousSession.get("/account/profile", 401);
        var passwordCheck = new Browser(client, base);
        var passwordLogin = passwordCheck.get("/login", 200);
        passwordCheck.loginFailed(csrf(passwordLogin.body()), "demo.student", DEMO_PASSWORD);
        check(passwordCheck.login("demo.student", NEW_PASSWORD, null).equals(CONTEXT + "/account/profile"),
                "New password authenticates");

        var lecturer = new Browser(client, base);
        check(lecturer.login("demo.lecturer", DEMO_PASSWORD, "/admin/users").equals(CONTEXT + "/lecturer"),
                "Return targets are filtered by the authenticated role");
        var lecturersProfile = lecturer.get("/account/profile", 200);
        check(lecturersProfile.body().contains("Employee Number") && lecturersProfile.body().contains("Department"),
                "Lecturer institutional profile");
        lecturer.get("/admin/users/edit?userId=2", 403);
        lecturer.post("/admin/users/status", Map.of("_csrf", csrf(lecturersProfile.body()), "enabled", "false",
                "userId", "4"), 403);

        var administrator = new Browser(client, base);
        check(administrator.login("admin@studypal.test", DEMO_PASSWORD, "/admin/users").equals(CONTEXT + "/admin/users"),
                "Login by email and allowlisted administrator destination");
        administrator.get("/admin", 200);
        var directory = administrator.get("/admin/users?roleFilter=STUDENT&statusFilter=DISABLED&keyword=blair", 200);
        check(directory.body().contains("Blair Goh") && !directory.body().contains("Casey Ng"), "Scoped directory");
        String adminToken = csrf(directory.body());
        administrator.get("/admin/users/status?userId=4&enabled=false", 405);
        administrator.post("/admin/users/status", Map.of("_csrf", adminToken, "userId", "1", "enabled", "false"),
                403);
        administrator.post("/admin/users/status", Map.of("_csrf", adminToken, "userId", "2", "enabled", "false"),
                409);
        administrator.post("/admin/users", Map.of("_csrf", adminToken, "action", "resetPassword"), 405);
        administrator.get("/admin/users?roleFilter=OTHER", 400);
        administerAccounts(administrator, adminToken);
        administerMajors(administrator, adminToken);

        administrator.post("/admin/users/status", Map.of("_csrf", adminToken, "userId", "4", "enabled", "false"),
                303);
        passwordCheck.get("/account/profile", 403);
        administrator.post("/admin/users/status", Map.of("_csrf", adminToken, "userId", "4", "enabled", "true"),
                303);
        passwordCheck.get("/account/profile", 401);
        lecturer.get("/logout", 405);
        lecturer.get("/account/profile", 200);
        lecturer.post("/logout", Map.of("_csrf", preLoginToken), 403);
        lecturer.post("/logout", Map.of("_csrf", csrf(lecturersProfile.body())), 303);
        lecturer.get("/account/profile", 401);

        var abuse = new Browser(client, base);
        String abuseToken = csrf(abuse.get("/login", 200).body());
        abuse.loginFailed(abuseToken, "abuse.1", WRONG_PASSWORD);
        var blocked = abuse.post("/login", Map.of("_csrf", abuseToken, "identifier", "demo.admin",
                "password", DEMO_PASSWORD), 429);
        check(blocked.headers().firstValue("retry-after").orElseThrow().equals("60"),
                "Login throttling is independent of spoofed forwarding headers");
    }

    private static void personal(Browser student, String token) throws Exception {
        String payload = "学习 <script>alert(1)</script>";
        student.post("/account/profile", Map.of("_csrf", token, "fullName", payload, "email", "owner@studypal.test",
                "phone", "+1 202-555-0150", "role", "ADMIN", "username", "forged.username",
                "userId", "1", "studentNo", "1", "status", "DISABLED", "majorId", "2"), 303);
        var updated = student.get("/account/profile?saved=true", 200).body();
        check(updated.contains("学习 &lt;script&gt;alert(1)&lt;/script&gt;") && !updated.contains(payload)
                && updated.contains("owner@studypal.test") && updated.contains("demo.student")
                && !updated.contains("forged.username") && updated.contains("Changes saved"),
                "Owner can edit permitted fields and user data is escaped");
        check(!student.get("/account/profile?saved=true", 200).body().contains("Changes saved"),
                "Refreshing a successful update does not repeat its notification");
        student.post("/account/profile", Map.of("_csrf", token, "fullName", "Duplicate",
                "email", "demo.lecturer"), 400);
        student.post("/account/profile", Map.of("_csrf", token, "fullName", "Duplicate",
                "email", "admin@studypal.test"), 409);
        student.get("/account/password", 200);
        student.post("/account/password", Map.of("_csrf", token, "currentPassword", DEMO_PASSWORD,
                "newPassword", NEW_PASSWORD, "confirmPassword", "different"), 400);
        student.post("/account/password", Map.of("_csrf", token, "currentPassword", WRONG_PASSWORD,
                "newPassword", NEW_PASSWORD, "confirmPassword", NEW_PASSWORD), 401);
        var changed = student.post("/account/password", Map.of("_csrf", token, "currentPassword", DEMO_PASSWORD,
                "newPassword", NEW_PASSWORD, "confirmPassword", NEW_PASSWORD), 303);
        check(location(changed).equals(CONTEXT + "/login"), "Password change redirects to sign-in");
        student.get("/account/password", 401);
    }

    private static void administerAccounts(Browser admin, String token) throws Exception {
        for (String role : List.of("STUDENT", "LECTURER", "ADMIN")) {
            var page = admin.get("/admin/users/new?newRole=" + role, 200);
            check(page.body().contains("Create Managed Account"), "Role-specific account form");
        }
        admin.post("/admin/users/new", Map.of("_csrf", token, "newRole", "LECTURER", "studentNo", "97001",
                "fullName", "Wrong Role Fields", "username", "w02.wrong.role", "email", "w02.wrong@studypal.test",
                "password", INITIAL, "employeeNo", "97002", "department", "W02"), 400);
        admin.post("/admin/users/new", Map.ofEntries(Map.entry("_csrf", token), Map.entry("newRole", "STUDENT"),
                Map.entry("fullName", "W02 Managed Student"), Map.entry("username", "w02.student"),
                Map.entry("email", "w02.student@studypal.test"), Map.entry("password", INITIAL),
                Map.entry("studentNo", "97001"), Map.entry("majorId", "1"), Map.entry("degreeLevel", "MASTER"),
                Map.entry("yearOfStudy", "2"), Map.entry("className", "W02")), 303);
        admin.post("/admin/users/new", Map.of("_csrf", token, "newRole", "LECTURER",
                "fullName", "W02 Managed Lecturer", "username", "w02.lecturer", "email", "w02.lecturer@studypal.test",
                "password", INITIAL, "employeeNo", "97002", "department", "W02 Teaching", "title", "PROFESSOR",
                "office", "B207"), 303);
        admin.post("/admin/users/new", Map.of("_csrf", token, "newRole", "ADMIN", "fullName", "W02 Managed Admin",
                "username", "w02.admin", "email", "w02.admin@studypal.test", "password", INITIAL, "adminNo", "97003",
                "department", "W02 Operations", "position", "Coordinator"), 303);
        admin.post("/admin/users/new", Map.of("_csrf", token, "newRole", "LECTURER", "fullName", "Duplicate",
                "username", "w02.duplicate", "email", "w02.duplicate@studypal.test", "password", INITIAL,
                "employeeNo", "97002", "department", "W02"), 409);
        admin.post("/admin/users/new", Map.of("_csrf", token, "newRole", "STUDENT", "fullName", "Invalid Major",
                "username", "w02.bad.major", "email", "w02.bad.major@studypal.test", "password", INITIAL,
                "studentNo", "97004", "majorId", "2147483647", "degreeLevel", "MASTER", "yearOfStudy", "2"), 404);
        long id = managedId(admin, "w02.student");
        admin.post("/admin/users/status", Map.of("_csrf", token, "userId", Long.toString(id), "enabled", "false"), 303);
        admin.post("/admin/users/edit", Map.ofEntries(Map.entry("_csrf", token), Map.entry("userId", Long.toString(id)),
                Map.entry("fullName", "Updated Managed Student"), Map.entry("email", "w02.updated@studypal.test"),
                Map.entry("majorId", "2"), Map.entry("degreeLevel", "DOCTORAL"), Map.entry("yearOfStudy", "3"),
                Map.entry("className", "W02 Edit"), Map.entry("username", "changed.username"),
                Map.entry("studentNo", "900"), Map.entry("role", "ADMIN"), Map.entry("status", "ACTIVE"),
                Map.entry("password", INITIAL)), 303);
        String detail = admin.get("/admin/users/edit?userId=" + id, 200).body();
        check(detail.contains("Updated Managed Student") && detail.contains("DISABLED")
                && detail.contains("Institutional number 97001") && detail.contains("w02.student")
                && detail.contains("W02 Edit") && !detail.contains("changed.username"), "Disabled target edit under P01");
        admin.post("/admin/users/status", Map.of("_csrf", token, "userId", Long.toString(id), "enabled", "true"), 303);
        long lecturer = managedId(admin, "w02.lecturer");
        admin.post("/admin/users/edit", Map.of("_csrf", token, "userId", Long.toString(lecturer),
                "fullName", "Updated Managed Lecturer", "email", "w02.lecturer@studypal.test",
                "department", "New Teaching", "office", "D10"), 303);
        check(admin.get("/admin/users/edit?userId=" + lecturer, 200).body().contains("New Teaching"),
                "Lecturer institution edit");
        long administrator = managedId(admin, "w02.admin");
        admin.post("/admin/users/edit", Map.of("_csrf", token, "userId", Long.toString(administrator),
                "fullName", "Updated Managed Admin", "email", "w02.admin@studypal.test",
                "department", "New Operations", "position", "Manager"), 303);
        check(admin.get("/admin/users/edit?userId=" + administrator, 200).body().contains("New Operations"),
                "Administrator institution edit");
    }

    private static void administerMajors(Browser admin, String token) throws Exception {
        var original = admin.get("/admin/majors", 200);
        check(original.body().contains("Major Management"), "Majors page renders");
        admin.post("/admin/majors", Map.of("_csrf", token, "action", "CREATE", "name", " "), 400);
        admin.post("/admin/majors", Map.of("_csrf", token, "action", "REMOVE", "majorId", "1"), 409);
        admin.post("/admin/majors", Map.of("action", "CREATE", "name", "No CSRF"), 403);
        for (int i = 0; i < 2; i++) {
            admin.post("/admin/majors", Map.of("_csrf", token, "action", "CREATE", "name", "W02 Major"), 303);
        }
        String results = admin.get("/admin/majors?saved=true", 200).body();
        var matching = Pattern.compile("id=\"major-(\\d+)\" name=\"name\" value=\"W02 Major\"").matcher(results);
        check(matching.find(), "Created major is listed");
        String id = matching.group(1);
        check(matching.find() && !id.equals(matching.group(1)), "Duplicate names retain distinct MajorIds");
        admin.post("/admin/majors", Map.of("_csrf", token, "action", "RENAME", "majorId", id,
                "name", "W02 Renamed <major>"), 303);
        check(admin.get("/admin/majors", 200).body().contains(
                "id=\"major-" + id + "\" name=\"name\" value=\"W02 Renamed &lt;major&gt;"),
                "Rename retains MajorId and escapes the attribute");
        admin.post("/admin/majors", Map.of("_csrf", token, "action", "REMOVE", "majorId", id), 303);
        check(!admin.get("/admin/majors", 200).body().contains("id=\"major-" + id + "\""), "Unreferenced major deleted");
    }

    private static long managedId(Browser admin, String keyword) throws Exception {
        var body = admin.get("/admin/users?keyword=" + encode(keyword), 200).body();
        var match = Pattern.compile("admin/users/edit\\?userId=(\\d+)").matcher(body);
        check(match.find(), "Managed account appears in the directory");
        return Long.parseLong(match.group(1));
    }

    private static String location(HttpResponse<String> response) {
        return response.headers().firstValue("location").orElseThrow();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static final class Browser {
        private final HttpClient client;
        private final URI base;
        private String cookie;
        private int forwarded;

        Browser(HttpClient client, URI base) {
            this.client = client;
            this.base = base;
        }

        String login(String identifier, String password, String target) throws Exception {
            String token = csrf(get("/login", 200).body());
            return location(post("/login", Map.of("_csrf", token, "identifier", identifier, "password", password,
                    "returnTo", target == null ? "" : target), 303));
        }

        String loginFailed(String token, String identifier, String password) throws Exception {
            String body = post("/login", Map.of("_csrf", token, "identifier", identifier, "password", password),
                    401).body();
            check(body.contains("Invalid username, email, or password."), "Generic credential failure");
            return body;
        }

        HttpResponse<String> get(String path, int expected) throws IOException, InterruptedException {
            return send(path, null, expected);
        }

        HttpResponse<String> post(String path, Map<String, String> fields, int expected)
                throws IOException, InterruptedException {
            var body = String.join("&", fields.entrySet().stream()
                    .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue())).toList());
            return send(path, body, expected);
        }

        private HttpResponse<String> send(String path, String body, int expected)
                throws IOException, InterruptedException {
            var request = HttpRequest.newBuilder(URI.create(base.toString() + path)).timeout(Duration.ofSeconds(25));
            request.header("X-Forwarded-For", "198.51.100." + (1 + forwarded++ % 250));
            if (cookie != null) {
                request.header("Cookie", cookie);
            }
            if (body != null) {
                request.header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(body));
            }
            var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            check(response.statusCode() == expected, path.split("\\?", 2)[0] + " expected " + expected
                    + " got " + response.statusCode());
            String html = response.body();
            for (String secret : List.of(DEMO_PASSWORD, INITIAL, NEW_PASSWORD, WRONG_PASSWORD, "$argon2id")) {
                check(!html.contains(secret), "No password or password hash in responses");
            }
            response.headers().firstValue("set-cookie").ifPresent(setCookie -> {
                check(setCookie.contains("HttpOnly") && setCookie.contains("SameSite=Lax")
                        && !setCookie.contains("Secure"), "Development session cookie attributes");
                cookie = setCookie.split(";", 2)[0];
            });
            if (!path.startsWith("/WEB-INF/")) {
                check(response.headers().firstValue("cache-control").orElse("").equals("no-store")
                        && response.headers().firstValue("content-security-policy").isPresent(),
                        path + " keeps security headers");
            }
            return response;
        }
    }
}

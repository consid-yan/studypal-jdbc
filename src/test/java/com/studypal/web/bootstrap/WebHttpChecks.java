package com.studypal.web.bootstrap;

import com.studypal.application.access.Actor;
import com.studypal.domain.id.UserId;
import com.studypal.web.filter.AuthenticationFilter;
import com.studypal.web.filter.CsrfFilter;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.loader.WebappLoader;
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
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static com.studypal.web.bootstrap.WebInfrastructureChecks.check;

/** Run after packaging, against a disposable MySQL schema loaded with schema and demo fixtures. */
public final class WebHttpChecks {
    private static final String DEMO_PASSWORD = "StudyPal-Demo-2026!";
    private static final String SECRET = "synthetic-sensitive-diagnostic";
    static final Pattern CSRF_FIELD = Pattern.compile("name=\"_csrf\" value=\"([A-Za-z0-9_-]{43})\"");

    public static void main(String[] args) throws Exception {
        check(List.of(args).equals(List.of("--isolated-mysql")), "Use a disposable schema with demo fixtures");
        Logger parserLogger = Logger.getLogger("org.apache.tomcat.util.http.Parameters");
        Level previousLevel = parserLogger.getLevel();
        parserLogger.setLevel(Level.WARNING);
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            runTomcat(client, true);
            runTomcat(client, false);
        } finally {
            parserLogger.setLevel(previousLevel);
        }
        System.out.println("WebHttpChecks passed");
    }

    private static void runTomcat(HttpClient client, boolean localHttp) throws Exception {
        System.setProperty("studypal.web.allowLocalHttp", Boolean.toString(localHttp));
        var app = new Tomcat();
        app.setBaseDir(Files.createTempDirectory("studypal-w01-tomcat-").toString());
        app.setPort(0);
        Connector http = app.getConnector();
        http.setProperty("address", "127.0.0.1");
        var context = app.addWebapp("/w01", Path.of("target/studypal").toAbsolutePath().toString());
        var loader = new WebappLoader();
        loader.setDelegate(true);
        context.setLoader(loader);
        // Test-only endpoints exercise failure and expiry paths alongside the production login and logout.
        var probe = new Probe();
        Tomcat.addServlet(context, "probe", probe);
        for (String path : List.of("/private", "/expire", "/fail", "/committed")) {
            context.addServletMapping(path, "probe");
        }
        Connector trusted = new Connector();
        if (!localHttp) {
            // Model connector metadata after TLS termination, without trusting request headers.
            trusted.setPort(0);
            trusted.setProperty("address", "127.0.0.1");
            trusted.setScheme("https");
            trusted.setSecure(true);
            app.getService().addConnector(trusted);
        }
        try {
            app.start();
            check(context.getState().isAvailable(), "Packaged Web application started");
            URI base = base(http);
            if (localHttp) {
                routesAndSessions(client, base, probe);
            } else {
                var spoofed = HttpRequest.newBuilder(base.resolve("/w01/login"))
                        .header("X-Forwarded-Proto", "https").build();
                status(client.send(spoofed, HttpResponse.BodyHandlers.ofString()), 403, "HTTP blocked by default");
                var login = request(client, base(trusted), "/login", null, null);
                status(login, 200, "Trusted secure connector");
                check(cookieHeader(login).contains("; secure"), "Production session cookie is Secure");
            }
        } finally {
            app.stop();
            app.destroy();
        }
    }

    private static URI base(Connector connector) {
        return URI.create("http://127.0.0.1:" + connector.getLocalPort());
    }

    private static void routesAndSessions(HttpClient client, URI base, Probe probe) throws Exception {
        var landing = request(client, base, "/", null, null);
        status(landing, 200, "Public welcome JSP");
        check(landing.body().contains("StudyPal Campus Console"), "Original welcome markup retained");
        securityHeaders(landing);
        for (String path : List.of("/assets/css/style.css", "/assets/css/workspace.css?v=4", "/assets/js/app.js")) {
            var asset = request(client, base, path, null, null);
            status(asset, 200, path);
            check(!asset.body().isBlank() && asset.headers().firstValue("cache-control").isEmpty(),
                    "Static assets are cacheable");
            check(asset.headers().firstValue("set-cookie").isEmpty(), "Static assets do not create sessions");
            check(header(asset, "x-content-type-options").equals("nosniff"), "Static MIME protection");
            check(path.contains(".css") ? header(asset, "content-type").startsWith("text/css")
                    : header(asset, "content-type").contains("javascript"), "Static asset MIME type");
        }
        status(request(client, base, "/private?userId=4", null, null), 401, "Request parameter cannot authenticate");
        status(request(client, base, "/login/extra", null, null), 401, "No broad login exemption");
        status(request(client, base, "/assets/private.txt", null, null), 401, "No broad assets exemption");
        for (String path : List.of("/auth.jsp", "/admin-users.jsp", "/sub-tasks.jsp", "/WEB-INF/jsp/task-detail.jsp")) {
            status(request(client, base, path, null, null), 404, "Legacy route unavailable");
        }
        status(request(client, base, "/auth.jsp", null, "action=register"), 404, "Legacy registration unreachable");
        status(request(client, base, "/login", null, credentials()), 403, "Login requires anonymous session token");

        Login login = login(client, base);
        var privatePage = request(client, base, "/private?userId=1", login.cookie(), null);
        status(privatePage, 200, "Protected GET");
        securityHeaders(privatePage);
        String[] values = privatePage.body().split("\\|");
        check(values[0].equals("4"), "Actor comes from authenticated identity");
        check(values[1].equals("1800"), "Configured inactivity limit is 30 minutes");
        String token = values[2];
        check(!token.equals(login.anonymousToken()) && token.matches("[A-Za-z0-9_-]{43}"),
                "Authentication rotates the CSRF token");
        status(request(client, base, "/private;jsessionid=" + login.cookie().split("=", 2)[1], null, null),
                401, "URL session ID is ignored");
        status(request(client, base, "/admin-users.jsp", login.cookie(), "_csrf=" + token),
                404, "Legacy JSP blocked for authenticated requests too");
        status(request(client, base, "/private", login.cookie(), "_csrf=" + login.anonymousToken()),
                403, "Old CSRF token is rejected");
        status(request(client, base, "/private?%5fcsrf=" + token, login.cookie(), "text=wrong"),
                403, "Encoded query parameter cannot supply CSRF token");
        status(request(client, base, "/private", login.cookie(), "_csrf=" + token + "&_csrf=" + token),
                403, "Duplicate CSRF token is rejected");
        status(request(client, base, "/private", login.cookie(), "_csrf=" + token + "&text=" + SECRET + "%"),
                400, "Malformed form encoding is rejected");
        String unicode = "学习 🎓 naïve";
        var posted = request(client, base, "/private", login.cookie(), "_csrf=" + token + "&text=" + encode(unicode));
        status(posted, 200, "Valid form token accepted");
        check(posted.body().equals(unicode) && header(posted, "content-type").contains("UTF-8"), "UTF-8 round trip");
        status(request(client, base, "/logout", login.cookie(), null), 405, "GET logout does not change state");
        status(request(client, base, "/logout", login.cookie(), "text=missing-token"), 403, "Logout is CSRF protected");

        var failure = request(client, base, "/fail", login.cookie(), null);
        status(failure, 500, "Unexpected exception");
        securityHeaders(failure);
        check(failure.body().equals("An unexpected error occurred." + System.lineSeparator())
                && !failure.body().contains(SECRET), "Error clears buffered output and hides exception text");
        var committed = request(client, base, "/committed", login.cookie(), null);
        status(committed, 200, "Committed HTTP response status retained");
        check(committed.body().equals("committed"), "Committed body is left intact");

        status(request(client, base, "/logout", login.cookie(), "_csrf=" + token), 303, "Successful logout PRG");
        status(request(client, base, "/private", login.cookie(), null), 401, "Logout invalidates the session");

        Login expiring = login(client, base);
        String expiryToken = request(client, base, "/private", expiring.cookie(), null).body().split("\\|")[2];
        status(request(client, base, "/expire", expiring.cookie(), "_csrf=" + expiryToken), 204,
                "Set test inactivity limit");
        Thread.sleep(1500);
        status(request(client, base, "/private", expiring.cookie(), null), 401, "Expired session rejected");

        Login disabled = login(client, base);
        var services = probe.components;
        services.accounts().disable(new Actor(new UserId(1)), new UserId(4));
        try {
            status(request(client, base, "/private", disabled.cookie(), null), 403, "Disabled account rejected");
        } finally {
            services.accounts().enable(new Actor(new UserId(1)), new UserId(4));
        }
        status(request(client, base, "/private", disabled.cookie(), null), 401,
                "The disabled account's old session stays invalid after re-enablement");
        var pending = request(client, base, "/login", null, null);
        String sharedCookie = rawCookie(pending);
        String submission = "_csrf=" + csrf(pending.body()) + "&" + credentials();
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = workers.submit(() -> request(client, base, "/login", sharedCookie, submission).statusCode());
            var second = workers.submit(() -> request(client, base, "/login", sharedCookie, submission).statusCode());
            check(Stream.of(first.get(), second.get()).sorted().toList().equals(List.of(303, 403)),
                    "Concurrent submissions can establish the anonymous session only once");
        }
    }

    private static Login login(HttpClient client, URI base) throws Exception {
        var anonymous = request(client, base, "/login", null, null);
        status(anonymous, 200, "Public login route");
        String cookie = cookieHeader(anonymous);
        check(cookie.contains("httponly") && cookie.contains("samesite=lax") && !cookie.contains("; secure"),
                "Explicit loopback development cookie policy");
        String token = csrf(anonymous.body());
        String anonymousCookie = rawCookie(anonymous);
        status(request(client, base, "/login", anonymousCookie, "_csrf=invalid&" + credentials()), 403,
                "Invalid login CSRF token rejected");
        var authenticated = request(client, base, "/login", anonymousCookie, "_csrf=" + token
                + "&" + credentials());
        status(authenticated, 303, "Successful authentication");
        check(header(authenticated, "location").equals("/w01/account/profile"),
                "Context-relative redirect with no session ID");
        String authenticatedCookie = rawCookie(authenticated);
        check(!authenticatedCookie.equals(anonymousCookie), "Session ID rotated");
        status(request(client, base, "/private", anonymousCookie, null), 401, "Pre-authentication ID is invalid");
        return new Login(authenticatedCookie, token);
    }

    static String csrf(String html) {
        var matcher = CSRF_FIELD.matcher(html);
        check(matcher.find(), "A generated CSRF token is present in the form");
        return matcher.group(1);
    }

    private static void securityHeaders(HttpResponse<String> response) {
        check("no-store".equals(header(response, "cache-control")), "Dynamic responses are not cached");
        check("nosniff".equals(header(response, "x-content-type-options")), "MIME header");
        check("DENY".equals(header(response, "x-frame-options")), "Clickjacking header");
        check("no-referrer".equals(header(response, "referrer-policy")), "Referrer policy");
        String csp = header(response, "content-security-policy");
        check(csp.contains("frame-ancestors 'none'") && csp.contains("form-action 'self'")
                && csp.contains("https://cdn.tailwindcss.com") && csp.contains("https://cdn.jsdelivr.net")
                && csp.contains("https://fonts.gstatic.com"), "CSP is enforced and permits existing resources");
    }

    private static HttpResponse<String> request(HttpClient client, URI base, String path, String cookie, String body)
            throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(base.resolve("/w01" + path)).timeout(Duration.ofSeconds(10));
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        if (body != null) {
            request.header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String credentials() {
        return "identifier=demo.student&password=" + encode(DEMO_PASSWORD);
    }

    static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String rawCookie(HttpResponse<String> response) {
        return header(response, "set-cookie").split(";", 2)[0];
    }

    private static String cookieHeader(HttpResponse<String> response) {
        return header(response, "set-cookie").toLowerCase(Locale.ROOT);
    }

    private static String header(HttpResponse<String> response, String name) {
        return response.headers().firstValue(name).orElseThrow(() -> new AssertionError("Missing header " + name));
    }

    private static void status(HttpResponse<String> response, int expected, String checkName) {
        check(response.statusCode() == expected, checkName + " expected " + expected + " got " + response.statusCode());
    }

    private record Login(String cookie, String anonymousToken) { }

    private static final class Probe extends HttpServlet {
        private ApplicationComponents components;

        @Override
        public void init() {
            components = ApplicationComponents.from(getServletContext());
        }

        @Override
        protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType("text/plain");
            String token = (String) request.getAttribute(CsrfFilter.VIEW_ATTRIBUTE);
            switch (request.getServletPath()) {
                case "/private" -> {
                    var actor = (Actor) request.getAttribute(AuthenticationFilter.ACTOR_ATTRIBUTE);
                    response.getWriter().print(actor.userId().value() + "|"
                            + request.getSession(false).getMaxInactiveInterval() + "|" + token);
                }
                case "/fail" -> {
                    response.getWriter().print(SECRET);
                    throw new IllegalStateException(SECRET);
                }
                case "/committed" -> {
                    response.getWriter().print("committed");
                    response.flushBuffer();
                    throw new IllegalStateException(SECRET);
                }
                default -> response.setStatus(405);
            }
        }

        @Override
        protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
            var parameters = new RequestParameters(request);
            switch (request.getServletPath()) {
                case "/expire" -> {
                    request.getSession(false).setMaxInactiveInterval(1);
                    response.setStatus(204);
                }
                case "/private" -> {
                    response.setContentType("text/plain");
                    response.getWriter().print(parameters.requiredString("text"));
                }
                default -> response.setStatus(405);
            }
        }

    }
}

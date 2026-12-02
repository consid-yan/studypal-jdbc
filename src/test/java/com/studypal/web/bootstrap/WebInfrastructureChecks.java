package com.studypal.web.bootstrap;

import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.application.assignment.port.LearningPlanner;
import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;
import com.studypal.domain.id.AssignmentId;
import com.studypal.domain.id.CourseId;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.account.Role;
import com.studypal.infrastructure.error.InfrastructureErrorCode;
import com.studypal.infrastructure.error.InfrastructureException;
import com.studypal.infrastructure.persistence.jdbc.JdbcConnectionProvider;
import com.studypal.infrastructure.persistence.jdbc.transaction.JdbcTransactionManager;
import com.studypal.web.error.ErrorMapper;
import com.studypal.web.error.RequestErrorCode;
import com.studypal.web.error.RequestException;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletException;
import jakarta.servlet.SessionCookieConfig;
import jakarta.servlet.http.HttpServletRequest;

import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** Executable Java 21 checks. Run in a separate JVM from other checks. */
public final class WebInfrastructureChecks {
    public static void main(String[] args) throws Exception {
        if (List.of(args).equals(List.of("--bootstrap"))) {
            missingDatabaseConfiguration();
            System.setProperty("studypal.db.url", "jdbc:mysql://127.0.0.1:1/w01_unreachable");
            System.setProperty("studypal.db.user", "w01");
            successfulWiring();
            return;
        }
        var command = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), WebInfrastructureChecks.class.getName(), "--bootstrap");
        command.environment().keySet().removeIf(name -> name.toUpperCase(Locale.ROOT).startsWith("STUDYPAL_"));
        check(command.inheritIO().start().waitFor() == 0, "Bootstrap checks passed");
        parameterParsing();
        errorClassification();
        System.out.println("WebInfrastructureChecks passed");
    }

    private static void missingDatabaseConfiguration() {
        var fixture = new Context();
        try {
            new ApplicationBootstrap().contextInitialized(new ServletContextEvent(fixture.context));
            throw new AssertionError("Missing configuration must abort startup");
        } catch (IllegalStateException expected) {
            check(expected.getCause() == null && fixture.attributes.isEmpty()
                    && fixture.logs.getFirst().contains("CONFIGURATION_FAILURE"), "Startup error is safe and typed");
        }
    }

    private static void successfulWiring() throws ReflectiveOperationException {
        var fixture = new Context();
        var bootstrap = new ApplicationBootstrap();
        var event = new ServletContextEvent(fixture.context);
        bootstrap.contextInitialized(event);
        var components = ApplicationComponents.from(fixture.context);
        check(components == ApplicationComponents.from(fixture.context), "One graph per context");
        check(Boolean.TRUE.equals(fixture.cookies.get("secure")) && "Lax".equals(fixture.cookies.get("SameSite")),
                "Production cookie defaults");

        Set<Object> graph = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var accessor : ApplicationComponents.class.getRecordComponents()) {
            visit(accessor.getAccessor().invoke(components), graph);
        }
        var managers = graph.stream().filter(JdbcTransactionManager.class::isInstance).toList();
        check(managers.size() == 1, "Exactly one transaction manager");
        var provider = ((JdbcTransactionManager) managers.getFirst()).connectionProvider();
        var adapters = graph.stream().filter(item -> item.getClass().getSimpleName().startsWith("Jdbc")
                && (item.getClass().getSimpleName().endsWith("Repository")
                || item.getClass().getSimpleName().endsWith("Queries"))).toList();
        check(adapters.size() == 17, "Twelve repositories and five query adapters");
        for (Object adapter : adapters) {
            var field = Stream.of(adapter.getClass().getDeclaredFields())
                    .filter(candidate -> candidate.getType() == JdbcConnectionProvider.class).findFirst().orElseThrow();
            field.setAccessible(true);
            check(field.get(adapter) == provider, "Adapter uses the transaction manager's exact provider");
        }
        var planner = graph.stream().filter(LearningPlanner.class::isInstance)
                .map(LearningPlanner.class::cast).findFirst().orElseThrow();
        try {
            planner.suggest("Synthetic assignment", null);
            throw new AssertionError("Missing AI configuration must fail only on planner use");
        } catch (ApplicationException expected) {
            check(expected.code() == ApplicationErrorCode.EXTERNAL_SERVICE_FAILURE, "Optional AI configuration");
        }
        bootstrap.contextDestroyed(event);
        check(fixture.attributes.isEmpty(), "Components removed on shutdown");
    }

    private static void visit(Object value, Set<Object> graph) throws IllegalAccessException {
        String name = value.getClass().getPackageName();
        if ((!name.startsWith("com.studypal.application") && !name.startsWith("com.studypal.infrastructure"))
                || !graph.add(value)) {
            return;
        }
        for (var field : value.getClass().getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                Object dependency = field.get(value);
                if (dependency != null) {
                    visit(dependency, graph);
                }
            }
        }
    }

    private static void parameterParsing() {
        var values = new HashMap<String, String[]>();
        var request = (HttpServletRequest) Proxy.newProxyInstance(WebInfrastructureChecks.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) -> values.get((String) args[0]));
        var parameters = new RequestParameters(request);
        assertRequestError(RequestErrorCode.MISSING_PARAMETER, () -> parameters.requiredString("absent"));
        values.put("blank", new String[]{" "});
        assertRequestError(RequestErrorCode.INVALID_PARAMETER, () -> parameters.requiredString("blank"));
        check(parameters.optionalString("blank").isEmpty(), "Blank optional fields are absent");

        values.put("name", new String[]{" 学习 🎓 "});
        values.put("id", new String[]{"9223372036854775807"});
        values.put("ids", new String[]{"2", "2", "7"});
        values.put("integer", new String[]{"-2147483648"});
        values.put("boolean", new String[]{"false"});
        values.put("role", new String[]{"STUDENT"});
        values.put("date", new String[]{"2028-02-29"});
        values.put("instant", new String[]{"2026-12-02T12:30:00+08:00"});
        values.put("local", new String[]{"2026-12-02T12:30"});
        check(parameters.requiredString("name").equals(" 学习 🎓 "), "Raw Unicode content is preserved");
        check(parameters.requiredId("id", UserId::new).equals(new UserId(Long.MAX_VALUE)), "Typed long boundary");
        check(parameters.optionalId("id", AssignmentId::new).orElseThrow().value() == Long.MAX_VALUE, "Optional ID");
        check(parameters.repeatedIds("ids", CourseId::new).equals(List.of(new CourseId(2), new CourseId(2),
                new CourseId(7))), "Repeated IDs preserve order");
        check(parameters.requiredInt("integer") == Integer.MIN_VALUE && !parameters.requiredBoolean("boolean"),
                "Integer and boolean values");
        check(parameters.requiredEnum("role", Role.class) == Role.STUDENT, "Exact enum");
        check(parameters.requiredDate("date").equals(LocalDate.of(2028, 2, 29)), "Calendar date");
        Instant utc = Instant.parse("2026-12-02T04:30:00Z");
        check(parameters.requiredInstant("instant").equals(utc), "Offset timestamp to UTC");
        check(parameters.requiredLocalTimestamp("local", ZoneId.of("Asia/Singapore")).equals(utc),
                "Local timestamp in explicit zone");
        values.put("bad", new String[]{"9223372036854775808"});
        assertRequestError(RequestErrorCode.INVALID_PARAMETER, () -> parameters.requiredId("bad", UserId::new));
        values.put("bad", new String[]{"2147483648"});
        assertRequestError(RequestErrorCode.INVALID_PARAMETER, () -> parameters.requiredInt("bad"));
        values.put("bad", new String[]{"0"});
        assertRequestError(RequestErrorCode.INVALID_PARAMETER, () -> parameters.requiredId("bad", UserId::new));
        assertRequestError(RequestErrorCode.INVALID_PARAMETER, () -> parameters.requiredBoolean("bad"));
        assertRequestError(RequestErrorCode.INVALID_PARAMETER, () -> parameters.requiredEnum("bad", Role.class));
        assertRequestError(RequestErrorCode.INVALID_PARAMETER, () -> parameters.requiredInstant("local"));
        assertRequestError(RequestErrorCode.INVALID_PARAMETER, () -> parameters.requiredString("ids"));
        for (String dst : List.of("2026-03-08T02:15", "2026-11-01T01:15")) {
            values.put("bad", new String[]{dst});
            assertRequestError(RequestErrorCode.INVALID_PARAMETER,
                    () -> parameters.requiredLocalTimestamp("bad", ZoneId.of("America/New_York")));
        }
    }

    private static void errorClassification() {
        Map<ApplicationErrorCode, Integer> expected = Map.ofEntries(
                Map.entry(ApplicationErrorCode.UNAUTHENTICATED, 401),
                Map.entry(ApplicationErrorCode.INVALID_CREDENTIALS, 401),
                Map.entry(ApplicationErrorCode.ACCESS_DENIED, 403),
                Map.entry(ApplicationErrorCode.ACCOUNT_DISABLED, 403),
                Map.entry(ApplicationErrorCode.NOT_ENROLLED, 403),
                Map.entry(ApplicationErrorCode.RESOURCE_NOT_FOUND, 404),
                Map.entry(ApplicationErrorCode.DUPLICATE_RESOURCE, 409),
                Map.entry(ApplicationErrorCode.ALREADY_ENROLLED, 409),
                Map.entry(ApplicationErrorCode.COURSE_ARCHIVED, 409),
                Map.entry(ApplicationErrorCode.CONFLICT, 409),
                Map.entry(ApplicationErrorCode.PERSISTENCE_FAILURE, 500),
                Map.entry(ApplicationErrorCode.PASSWORD_HASHING_FAILURE, 500),
                Map.entry(ApplicationErrorCode.EXTERNAL_SERVICE_FAILURE, 502));
        for (var code : ApplicationErrorCode.values()) {
            check(ErrorMapper.status(new ApplicationException(code, "secret")) == expected.get(code), code.name());
        }
        check(ErrorMapper.status(new DomainException(DomainErrorCode.INVALID_VALUE, "secret")) == 400, "Domain input");
        check(ErrorMapper.status(new DomainException(DomainErrorCode.INVALID_STATE_TRANSITION, "secret")) == 409,
                "Lifecycle conflict");
        var database = new InfrastructureException(InfrastructureErrorCode.DATABASE_UNAVAILABLE,
                "synthetic database settings", new SQLException("synthetic SQL"));
        var persistence = new ApplicationException(ApplicationErrorCode.PERSISTENCE_FAILURE, "synthetic key", database);
        var wrapped = new ServletException("synthetic unsafe response", persistence);
        check(ErrorMapper.status(wrapped) == 503, "Unwrap Servlet and preserve a specific database classification");
        var upstream = new ApplicationException(ApplicationErrorCode.EXTERNAL_SERVICE_FAILURE, "secret",
                new InfrastructureException(InfrastructureErrorCode.EXTERNAL_SERVICE_TIMEOUT, "secret"));
        check(ErrorMapper.status(upstream) == 504, "Preserve timeout");
        String diagnostic = ErrorMapper.diagnostic(wrapped);
        check(diagnostic.contains("PERSISTENCE_FAILURE") && diagnostic.contains("DATABASE_UNAVAILABLE")
                && diagnostic.contains("java.sql.SQLException") && diagnostic.contains("errorClassification")
                && !diagnostic.contains("synthetic"), "Diagnostics preserve typed and stack data without messages");
    }

    private static void assertRequestError(RequestErrorCode code, Runnable action) {
        try {
            action.run();
        } catch (RequestException expected) {
            check(expected.code() == code, code.name());
            return;
        }
        throw new AssertionError("Expected " + code);
    }

    static void check(boolean condition, String description) {
        if (!condition) {
            throw new AssertionError(description);
        }
    }

    private static final class Context {
        final Map<String, Object> attributes = new HashMap<>();
        final Map<String, Object> cookies = new HashMap<>();
        final List<String> logs = new ArrayList<>();
        final ServletContext context;

        Context() {
            ClassLoader loader = getClass().getClassLoader();
            var webLoader = new ClassLoader(loader) { };
            var config = (SessionCookieConfig) Proxy.newProxyInstance(loader, new Class<?>[]{SessionCookieConfig.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "setSecure" -> cookies.put("secure", args[0]);
                        case "setAttribute" -> cookies.put((String) args[0], args[1]);
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
            context = (ServletContext) Proxy.newProxyInstance(loader, new Class<?>[]{ServletContext.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getSessionCookieConfig" -> config;
                        case "getClassLoader" -> webLoader;
                        case "setAttribute" -> attributes.put((String) args[0], args[1]);
                        case "getAttribute" -> attributes.get(args[0]);
                        case "removeAttribute" -> attributes.remove(args[0]);
                        case "log" -> logs.add((String) args[0]);
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
    }
}

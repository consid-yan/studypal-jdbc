package com.studypal;

import com.mysql.cj.jdbc.MysqlDataSource;
import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.infrastructure.ai.OpenAiCompatibleLearningPlanner;
import com.studypal.infrastructure.config.AiConfig;
import com.studypal.infrastructure.config.DatabaseConfig;
import com.studypal.infrastructure.error.InfrastructureException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static com.studypal.JdbcTransactionChecks.check;
import static com.studypal.JdbcTransactionChecks.expect;

public final class DeploymentConfigurationChecks {
    private static final String MARKER = "test-only-credential-marker";
    private static final Pattern PRIVATE_ENTRY = Pattern.compile("""
            (?:^|/)(?:studypal-[^/]*\\.properties|[^/]*[-.]local\\.(?:properties|yaml|yml)|\
            [^/]*(?:secret|credential)[^/]*\\.(?:properties|yaml|yml|json)|[^/]*\\.env(?:\\.[^/]*)?)(?:/|$)|\
            (?:^|/)(?:secrets|credentials|config/environments)/""", Pattern.CASE_INSENSITIVE);

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && !args[0].endsWith(".war")) {
            checkChild(args[0]);
            return;
        }
        check(args.length == 1, "Pass the path of the packaged WAR");
        Path settings = Files.createTempFile("studypal-config-", ".properties");
        try {
            Files.writeString(settings, """
                    studypal.db.url=jdbc:mysql://localhost/file_settings
                    studypal.db.user=file-user
                    studypal.ai.apiUrl=https://example.invalid/v1
                    studypal.ai.apiKey=file-placeholder
                    studypal.ai.model=file-model
                    """);
            runChild("file", List.of(), Map.of("STUDYPAL_CONFIG", settings.toString()));
            var environment = Map.of("STUDYPAL_CONFIG", settings.toString(),
                    "STUDYPAL_DB_URL", "jdbc:mysql://localhost/env_settings", "STUDYPAL_AI_MODEL", "env-model");
            runChild("environment", List.of(), environment);
            runChild("jvm", List.of("-Dstudypal.config=" + settings,
                            "-Dstudypal.db.url=jdbc:mysql://localhost/jvm_settings", "-Dstudypal.ai.model=jvm-model"),
                    Map.of("STUDYPAL_CONFIG", settings.resolveSibling(MARKER).toString(),
                            "STUDYPAL_DB_URL", "jdbc:mysql://localhost/env_settings", "STUDYPAL_AI_MODEL", "env-model"));
            runChild("optional", List.of(), Map.of(
                    "STUDYPAL_DB_URL", "jdbc:mysql://localhost/optional_settings", "STUDYPAL_DB_USER", "env-user"));
            runChild("redacted", List.of("-Dstudypal.db.url=jdbc:mysql://localhost/db?password=" + MARKER,
                            "-Dstudypal.db.user=file-user", "-Dstudypal.ai.apiUrl=https://" + MARKER + "@example.invalid",
                            "-Dstudypal.ai.apiKey=" + MARKER, "-Dstudypal.ai.model=test"), Map.of());
            runChild("unreadable", List.of("-Dstudypal.config=" + settings.resolveSibling(MARKER)), Map.of());
            auditWar(Path.of(args[0]));
        } finally {
            Files.delete(settings);
        }
        System.out.println("Passed deployment configuration precedence, optional AI, diagnostics, and WAR audit.");
    }

    private static void runChild(String scenario, List<String> properties, Map<String, String> environment)
            throws IOException, InterruptedException {
        var command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path")));
        command.addAll(properties);
        command.add(DeploymentConfigurationChecks.class.getName());
        command.add(scenario);
        var builder = new ProcessBuilder(command).inheritIO();
        builder.environment().keySet().removeIf(key -> key.toUpperCase(Locale.ROOT).startsWith("STUDYPAL_")
                || List.of("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS").contains(key));
        builder.environment().putAll(environment);
        Process child = builder.start();
        if (!child.waitFor(15, TimeUnit.SECONDS)) {
            child.destroyForcibly();
            throw new AssertionError("Configuration scenario timed out: " + scenario);
        }
        check(child.exitValue() == 0, "Configuration scenario failed: " + scenario);
    }

    private static void checkChild(String scenario) {
        switch (scenario) {
            case "file" -> assertSources("file", "file");
            case "environment" -> assertSources("env", "env");
            case "jvm" -> assertSources("jvm", "jvm");
            case "optional" -> {
                var dataSource = (MysqlDataSource) DatabaseConfig.dataSource();
                check(dataSource.getURL().contains("/optional_settings?") && dataSource.getUser().equals("env-user"),
                        "Database must load from the environment without AI settings");
                var planner = new OpenAiCompatibleLearningPlanner();
                var unavailable = expect(ApplicationException.class, () -> planner.suggest("Exercise", "Description"));
                check(unavailable.code() == ApplicationErrorCode.EXTERNAL_SERVICE_FAILURE,
                        "Missing AI settings must fail only when requesting AI planning");
            }
            case "redacted", "unreadable" -> {
                assertRedacted(expect(InfrastructureException.class, DatabaseConfig::dataSource));
                assertRedacted(expect(InfrastructureException.class, AiConfig::load));
            }
            default -> throw new AssertionError("Unknown configuration scenario");
        }
    }

    private static void assertSources(String database, String model) {
        var dataSource = (MysqlDataSource) DatabaseConfig.dataSource();
        var ai = AiConfig.load();
        check(dataSource.getURL().contains("/" + database + "_settings?") && dataSource.getUser().equals("file-user"),
                "Database settings must resolve independently in precedence order");
        check(ai.model().equals(model + "-model") && ai.apiKey().equals("file-placeholder")
                        && ai.endpoint().getPath().equals("/v1/chat/completions")
                        && !ai.toString().contains(ai.apiKey()),
                "AI settings must resolve independently and redact credential values");
    }

    private static void assertRedacted(InfrastructureException failure) {
        check(!failure.toString().contains(MARKER) && failure.getCause() == null,
                "Configuration diagnostics must omit credentials and raw lower-level causes");
    }

    private static void auditWar(Path path) throws IOException {
        try (var war = new ZipFile(path.toFile())) {
            var privateEntries = war.stream().map(ZipEntry::getName)
                    .filter(name -> PRIVATE_ENTRY.matcher(name).find()).toList();
            check(privateEntries.isEmpty(), "WAR includes private configuration paths: " + privateEntries);
            for (String resource : List.of("WEB-INF/classes/studypal-local.properties.example", "WEB-INF/web.xml",
                    "WEB-INF/classes/com/studypal/infrastructure/config/DatabaseConfig.class", "assets/js/app.js")) {
                check(war.getEntry(resource) != null, "WAR is missing " + resource);
            }
            var template = new Properties();
            try (var input = war.getInputStream(war.getEntry("WEB-INF/classes/studypal-local.properties.example"))) {
                template.load(input);
            }
            check(template.getProperty("studypal.db.password", "").isBlank()
                            && template.getProperty("studypal.ai.apiKey", "").isBlank(),
                    "Packaged example must leave database and AI secrets blank");
        }
    }
}

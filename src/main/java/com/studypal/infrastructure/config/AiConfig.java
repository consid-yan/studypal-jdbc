package com.studypal.infrastructure.config;

import com.studypal.infrastructure.error.InfrastructureErrorCode;
import com.studypal.infrastructure.error.InfrastructureException;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Properties;

public record AiConfig(URI endpoint, String apiKey, String model, Duration connectTimeout,
                       Duration requestTimeout, ResponseFormat responseFormat) {
    private static final String COMPLETIONS_PATH = "/chat/completions";

    public enum ResponseFormat {
        PROMPT, JSON_OBJECT, JSON_SCHEMA
    }

    /** Resolves the integration settings on first use of the planner. */
    public static AiConfig load() {
        try {
            Properties local = ExternalConfig.load();
            String enabled = setting(local, "enabled", "ENABLED");
            if ("false".equalsIgnoreCase(enabled)) {
                throw invalidConfig("AI planning is disabled.");
            }
            if (enabled != null && !"true".equalsIgnoreCase(enabled)) {
                throw invalidConfig("The AI enabled setting must be true or false.");
            }

            String url = setting(local, "apiUrl", "API_URL");
            String key = setting(local, "apiKey", "API_KEY");
            String model = setting(local, "model", "MODEL");
            if (url == null || key == null || model == null) {
                throw invalidConfig("AI endpoint, API key and model are required to use planning.");
            }
            if (!key.matches("[!-~]+")) {
                throw invalidConfig("The AI API key is invalid.");
            }

            return new AiConfig(endpoint(url), key, model,
                    timeout(setting(local, "connectTimeoutMs", "CONNECT_TIMEOUT_MS"), 5_000),
                    timeout(setting(local, "requestTimeoutMs", "REQUEST_TIMEOUT_MS"), 30_000),
                    responseFormat(setting(local, "responseFormat", "RESPONSE_FORMAT")));
        } catch (IOException | IllegalArgumentException | SecurityException failure) {
            // Configuration diagnostics may include the original setting value or file path.
            throw invalidConfig("Could not read or validate the AI configuration.");
        }
    }

    private static URI endpoint(String value) {
        URI uri = URI.create(value);
        String host = uri.getHost();
        boolean loopback = "127.0.0.1".equals(host) || "[::1]".equals(host);
        boolean https = "https".equalsIgnoreCase(uri.getScheme());
        boolean localHttp = loopback && "http".equalsIgnoreCase(uri.getScheme());
        if ((!https && !localHttp) || host == null || uri.getPort() == 0 || uri.getPort() > 65535
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw invalidConfig("The AI endpoint must use HTTPS, or HTTP on a numeric loopback address.");
        }
        String base = value.replaceFirst("/+$", "");
        return URI.create(base.endsWith(COMPLETIONS_PATH) ? base : base + COMPLETIONS_PATH);
    }

    private static Duration timeout(String value, long defaultMillis) {
        long millis = value == null ? defaultMillis : Long.parseLong(value);
        if (millis < 1 || millis > 300_000) {
            throw invalidConfig("AI timeouts must be between 1 and 300000 milliseconds.");
        }
        return Duration.ofMillis(millis);
    }

    private static ResponseFormat responseFormat(String value) {
        if (value == null) {
            return ResponseFormat.PROMPT;
        }
        return switch (value) {
            case "prompt" -> ResponseFormat.PROMPT;
            case "json_object" -> ResponseFormat.JSON_OBJECT;
            case "json_schema" -> ResponseFormat.JSON_SCHEMA;
            default -> throw invalidConfig("The AI response format must be prompt, json_object or json_schema.");
        };
    }

    private static String setting(Properties local, String property, String environment) {
        String value = ExternalConfig.setting(local, "studypal.ai." + property, "STUDYPAL_AI_" + environment);
        return value == null ? null : value.strip();
    }

    private static InfrastructureException invalidConfig(String message) {
        return new InfrastructureException(InfrastructureErrorCode.CONFIGURATION_FAILURE, message);
    }

    @Override
    public String toString() {
        return "AiConfig[REDACTED]";
    }
}

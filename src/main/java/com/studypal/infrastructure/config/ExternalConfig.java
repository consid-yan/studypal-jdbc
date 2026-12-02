package com.studypal.infrastructure.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

final class ExternalConfig {
    private ExternalConfig() { }

    static Properties load() throws IOException {
        Properties local = new Properties();
        String path = setting(local, "studypal.config", "STUDYPAL_CONFIG");
        if (path != null) {
            try (var input = Files.newInputStream(Path.of(path))) {
                local.load(input);
            }
        }
        return local;
    }

    static String setting(Properties local, String property, String environment) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) {
            value = System.getenv(environment);
        }
        if (value == null || value.isBlank()) {
            value = local.getProperty(property);
        }
        return value == null || value.isBlank() ? null : value;
    }
}

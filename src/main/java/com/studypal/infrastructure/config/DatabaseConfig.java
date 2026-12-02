package com.studypal.infrastructure.config;

import com.mysql.cj.conf.ConnectionUrl;
import com.mysql.cj.conf.ConnectionUrlParser;
import com.mysql.cj.conf.HostInfo;
import com.mysql.cj.conf.PropertyKey;
import com.mysql.cj.jdbc.JdbcPropertySetImpl;
import com.mysql.cj.jdbc.MysqlDataSource;
import com.studypal.infrastructure.error.InfrastructureErrorCode;
import com.studypal.infrastructure.error.InfrastructureException;

import javax.sql.DataSource;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;

public final class DatabaseConfig {
    private static final Map<String, String> CONNECTION_OPTIONS = Map.of(
            "connectionTimeZone", "+00:00",
            "forceConnectionTimeZoneToSession", "true",
            "preserveInstants", "true",
            "autoReconnect", "false",
            "characterEncoding", "UTF-8",
            "connectionCollation", "utf8mb4_general_ci");

    private DatabaseConfig() {
    }

    public static DataSource dataSource() {
        Properties local = loadLocalConfig();
        String url = ExternalConfig.setting(local, "studypal.db.url", "STUDYPAL_DB_URL");
        String user = ExternalConfig.setting(local, "studypal.db.user", "STUDYPAL_DB_USER");
        String password = ExternalConfig.setting(local, "studypal.db.password", "STUDYPAL_DB_PASSWORD");
        if (url == null || user == null) {
            throw configurationFailure("Database URL and user are required.");
        }

        MysqlDataSource source = new MysqlDataSource();
        source.setURL(configureUrl(url));
        source.setUser(user);
        source.setPassword(password == null ? "" : password);
        return source;
    }

    private static String configureUrl(String url) {
        try {
            ConnectionUrlParser parser = ConnectionUrlParser.parseConnectionString(url);
            Map<String, String> options = new LinkedHashMap<>();
            parser.getProperties().forEach((key, value) -> options.put(PropertyKey.normalizeCase(key), value));
            options.remove("serverTimezone");
            options.putAll(CONNECTION_OPTIONS);
            String query = options.entrySet().stream()
                    .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
                    .collect(Collectors.joining("&"));
            int queryStart = url.indexOf('?');
            String configured = (queryStart < 0 ? url : url.substring(0, queryStart)) + "?" + query;

            ConnectionUrl parsed = ConnectionUrl.getConnectionUrlInstance(configured, null);
            if (parsed.getType() != ConnectionUrl.Type.SINGLE_CONNECTION || parsed.getDatabase().isBlank()) {
                throw configurationFailure("A single-server MySQL JDBC URL with a database is required.");
            }
            HostInfo host = parsed.getMainHost();
            if (host.getUser() != null || host.getPassword() != null) {
                throw configurationFailure("Use the separate database user and password settings for credentials.");
            }
            if (host.getPort() < 1 || host.getPort() > 65535) {
                throw configurationFailure("The MySQL JDBC URL has an invalid port.");
            }
            Map<String, String> effectiveOptions = host.getHostProperties();
            if (effectiveOptions.containsKey("serverTimezone") || !effectiveOptions.entrySet()
                    .containsAll(CONNECTION_OPTIONS.entrySet())) {
                throw configurationFailure("The MySQL JDBC URL conflicts with required connection settings.");
            }
            new JdbcPropertySetImpl().initializeProperties(host.exposeAsProperties());
            return configured;
        } catch (InfrastructureException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            // The connector can include raw URL values in configuration diagnostics.
            throw configurationFailure("The MySQL JDBC URL or its connection options are invalid.");
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static Properties loadLocalConfig() {
        try {
            return ExternalConfig.load();
        } catch (IOException | IllegalArgumentException | SecurityException failure) {
            throw configurationFailure("Could not read the local database configuration.");
        }
    }

    private static InfrastructureException configurationFailure(String message) {
        return new InfrastructureException(InfrastructureErrorCode.CONFIGURATION_FAILURE, message);
    }
}

package com.komus.loganalyzer.config;

import java.io.IOException;
import java.util.Map;
import java.util.Properties;

/**
 * Kibana connection resolved server-side only, same chain as HAC credentials:
 * system property → environment → local {@code config.properties}.
 * URL defaults to the monitoring Kibana; username/password have no defaults.
 * The password is never printed anywhere.
 */
public final class KibanaConfig {

    public static final String DEFAULT_URL = "https://kibana-vk.monitoring.komus.net";

    private final String url;
    private final String username;
    private final String password;

    public KibanaConfig(String url, String username, String password) {
        this.url = (url == null || url.trim().isEmpty()) ? DEFAULT_URL : stripTrailingSlash(url.trim());
        this.username = username == null ? "" : username.trim();
        this.password = password == null ? "" : password;
    }

    public static KibanaConfig resolve() {
        Properties file = new Properties();
        try {
            file = AppConfig.loadPropertiesFile(null);
        } catch (IOException ignored) {
            // Treated as "not configured" below with a human message.
        }
        return from(System.getProperties(), System.getenv(), file);
    }

    static KibanaConfig from(Properties sysProps, Map<String, String> env, Properties file) {
        String url = firstNonBlank(
                sysProps == null ? null : sysProps.getProperty("kibana.url"),
                env == null ? null : env.get("KIBANA_URL"),
                file == null ? null : file.getProperty("kibana.url"));
        String username = firstNonBlank(
                sysProps == null ? null : sysProps.getProperty("kibana.username"),
                env == null ? null : env.get("KIBANA_USERNAME"),
                file == null ? null : file.getProperty("kibana.username"));
        String password = firstNonBlank(
                sysProps == null ? null : sysProps.getProperty("kibana.password"),
                env == null ? null : env.get("KIBANA_PASSWORD"),
                file == null ? null : file.getProperty("kibana.password"));
        return new KibanaConfig(url, username, password);
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) {
                return v;
            }
        }
        return null;
    }

    private static String stripTrailingSlash(String url) {
        String u = url;
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        return u;
    }

    public String getUrl() { return url; }
    public String getUsername() { return username; }
    public String getPassword() { return password; }

    public boolean isComplete() {
        return !username.isEmpty() && !password.isEmpty();
    }

    /** Human message for the UI when Kibana credentials are not configured. */
    public String missingMessage() {
        return "Не заданы креды Kibana. Заполните kibana.username и kibana.password в локальном файле "
                + "config.properties (шаблон — config.properties.example) либо задайте переменные окружения "
                + "KIBANA_USERNAME и KIBANA_PASSWORD, затем повторите поиск.";
    }
}

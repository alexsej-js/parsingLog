package com.komus.loganalyzer.config;

import java.io.IOException;
import java.util.Map;
import java.util.Properties;

/**
 * HAC credentials resolved server-side only: system property
 * ({@code -Dhac.username}) → environment ({@code HAC_USERNAME} /
 * {@code HAC_PASSWORD}) → local {@code config.properties}
 * ({@code hac.username} / {@code hac.password}). This is the same chain
 * the CLI has always used; the web form never sees credentials.
 * The password is never printed anywhere.
 */
public final class HacCredentials {

    public static final String CONFIG_FILE_NAME = "config.properties";

    private final String username;
    private final String password;

    public HacCredentials(String username, String password) {
        this.username = username == null ? "" : username.trim();
        this.password = password == null ? "" : password;
    }

    public static HacCredentials resolve() {
        Properties file = new Properties();
        try {
            file = AppConfig.loadPropertiesFile(null);
        } catch (IOException ignored) {
            // Treated as "not configured" below with a human message.
        }
        return from(System.getProperties(), System.getenv(), file);
    }

    static HacCredentials from(Properties sysProps, Map<String, String> env, Properties file) {
        String username = firstNonBlank(
                sysProps == null ? null : sysProps.getProperty("hac.username"),
                env == null ? null : env.get("HAC_USERNAME"),
                file == null ? null : file.getProperty("hac.username"));
        String password = firstNonBlank(
                sysProps == null ? null : sysProps.getProperty("hac.password"),
                env == null ? null : env.get("HAC_PASSWORD"),
                file == null ? null : file.getProperty("hac.password"));
        return new HacCredentials(username, password);
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) {
                return v;
            }
        }
        return null;
    }

    public String getUsername() { return username; }
    public String getPassword() { return password; }

    public boolean isComplete() {
        return !username.isEmpty() && !password.isEmpty();
    }

    /** Human message for the UI when credentials are not configured. Never contains secrets. */
    public String missingMessage() {
        return "Не заданы креды HAC. Заполните hac.username и hac.password в локальном файле "
                + CONFIG_FILE_NAME + " (создайте его из шаблона config.properties.example рядом с "
                + "приложением или в рабочей папке запуска) либо задайте переменные окружения "
                + "HAC_USERNAME и HAC_PASSWORD, затем повторите запрос. Креды в браузере не вводятся.";
    }
}

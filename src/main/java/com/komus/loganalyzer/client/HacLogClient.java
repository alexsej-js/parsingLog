package com.komus.loganalyzer.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.komus.loganalyzer.config.AppConfig;
import okhttp3.Credentials;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Fetches tomcat console log tail via HAC Groovy scripting endpoint.
 */
public final class HacLogClient {

    private static final MediaType FORM = MediaType.parse("application/x-www-form-urlencoded; charset=UTF-8");

    private final AppConfig config;
    private final OkHttpClient httpClient;
    private final ObjectMapper mapper;

    public HacLogClient(AppConfig config) {
        this(config, buildClient(config), new ObjectMapper());
    }

    HacLogClient(AppConfig config, OkHttpClient httpClient, ObjectMapper mapper) {
        this.config = config;
        this.httpClient = httpClient;
        this.mapper = mapper;
    }

    private static OkHttpClient buildClient(AppConfig config) {
        OkHttpClient.Builder builder = new OkHttpClient.Builder()
                .followRedirects(true)
                .connectTimeout(config.getConnectTimeoutSeconds(), TimeUnit.SECONDS)
                .readTimeout(config.getReadTimeoutSeconds(), TimeUnit.SECONDS)
                .writeTimeout(config.getWriteTimeoutSeconds(), TimeUnit.SECONDS);

        if (config.isInsecureSsl()) {
            applyInsecureSsl(builder);
        }
        return builder.build();
    }

    private static void applyInsecureSsl(OkHttpClient.Builder builder) {
        try {
            X509TrustManager trustAll = new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            };
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, new TrustManager[]{trustAll}, new SecureRandom());
            builder.sslSocketFactory(sslContext.getSocketFactory(), trustAll);
            builder.hostnameVerifier((hostname, session) -> true);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to configure insecure SSL", e);
        }
    }

    /** PIM tail is fixed at 1000 lines, as in the user's PIM script (not tied to the console tail). */
    public static final int PIM_TAIL_LINES = 1000;

    private static final java.time.format.DateTimeFormatter STRICT_LOG_DATE =
            java.time.format.DateTimeFormatter.ofPattern("uuuuMMdd")
                    .withResolverStyle(java.time.format.ResolverStyle.STRICT);

    /**
     * Strict YYYYMMDD validation (8 digits, real calendar date). The date is embedded
     * into a Groovy script and a shell tail command, so nothing else may pass through.
     */
    static void validateLogDate(String logDate) {
        if (logDate == null || !logDate.matches("\\d{8}")) {
            throw new IllegalArgumentException("log.date must be yyyyMMdd (8 digits), got: " + logDate);
        }
        try {
            java.time.LocalDate.parse(logDate, STRICT_LOG_DATE);
        } catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException("log.date is not a real calendar date: " + logDate);
        }
    }

    static String buildConsoleScript(int tailLines, String logDate) {
        validateLogDate(logDate);
        if (tailLines <= 0) {
            throw new IllegalArgumentException("tail.lines must be > 0");
        }
        return "println \"tail -n " + tailLines
                + " ../../../../log/tomcat/console-" + logDate + ".log\".execute().text";
    }

    static String buildPimScript(String logDate) {
        // "Today" is the same reference the app uses for the default log date
        // (AppConfig: LocalDate.now()), not a second clock.
        return buildPimScript(logDate, java.time.LocalDate.now());
    }

    /**
     * Today's PIM log is the rolling {@code pim-current-day.log}; any other date
     * uses the dated {@code pim-yyyyMMdd.log}. The user date is strictly validated
     * first and is not substituted into the current-day script at all.
     */
    static String buildPimScript(String logDate, java.time.LocalDate today) {
        validateLogDate(logDate);
        String todayText = today.format(java.time.format.DateTimeFormatter.ofPattern("uuuuMMdd"));
        if (logDate.equals(todayText)) {
            return "println \"tail -n " + PIM_TAIL_LINES
                    + " ../../../../log/integration/pim/pim-current-day.log\".execute().text";
        }
        return "println \"tail -n " + PIM_TAIL_LINES
                + " ../../../../log/integration/pim/pim-" + logDate + ".log\".execute().text";
    }

    /**
     * Returns raw log text from HAC {@code outputText}.
     */
    public String fetchConsoleLog() throws IOException {
        return fetchConsoleLog(config.getHacUrl());
    }

    /** Console log from a specific node HAC URL (same tail/date/credentials). */
    public String fetchConsoleLog(String hacUrl) throws IOException {
        return executeScript(buildConsoleScript(config.getTailLines(), config.getLogDate()), hacUrl);
    }

    /** Returns raw PIM log text (tail 1000) for the same configured date. */
    public String fetchPimLog() throws IOException {
        return fetchPimLog(config.getHacUrl());
    }

    /** PIM log from a specific node HAC URL (same date/credentials). */
    public String fetchPimLog(String hacUrl) throws IOException {
        return executeScript(buildPimScript(config.getLogDate()), hacUrl);
    }

    private String executeScript(String script, String hacUrl) throws IOException {
        String body = "script=" + urlEncode(script) + "&scriptType=groovy&commit=false";

        Request request = new Request.Builder()
                .url(hacUrl)
                .post(RequestBody.create(body, FORM))
                .addHeader("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .addHeader("Accept", "application/json")
                .addHeader("X-Requested-With", "XMLHttpRequest")
                .addHeader("Authorization", Credentials.basic(config.getUsername(), config.getPassword()))
                .addHeader("User-Agent", "komus-log-analyzer/1.0")
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            String responseBody = response.body() != null ? response.body().string() : "";
            if (!response.isSuccessful()) {
                throw new IOException("HAC HTTP " + response.code() + ": "
                        + truncate(responseBody, 500));
            }
            return extractOutputText(responseBody);
        }
    }

    private String extractOutputText(String responseBody) throws IOException {
        if (responseBody == null || responseBody.trim().isEmpty()) {
            throw new IOException("Empty response from HAC");
        }
        String trimmed = responseBody.trim();
        if (!trimmed.startsWith("{")) {
            throw new IOException("Response is not JSON. First chars: " + truncate(trimmed, 500));
        }
        JsonNode root = mapper.readTree(trimmed);
        String outputText = root.path("outputText").asText("");
        if (outputText.isEmpty()) {
            String stacktrace = root.path("stacktraceText").asText("");
            if (!stacktrace.isEmpty()) {
                throw new IOException("HAC script error: " + truncate(stacktrace, 500));
            }
            throw new IOException("Field outputText is empty. Log file may be missing for date "
                    + config.getLogDate());
        }
        return outputText;
    }

    private static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 not supported", e);
        }
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}

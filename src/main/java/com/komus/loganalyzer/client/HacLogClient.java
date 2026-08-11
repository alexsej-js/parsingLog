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

    /**
     * Returns raw log text from HAC {@code outputText}.
     */
    public String fetchConsoleLog() throws IOException {
        String script = "println \"tail -n " + config.getTailLines()
                + " ../../../../log/tomcat/console-" + config.getLogDate() + ".log\".execute().text";
        String body = "script=" + urlEncode(script) + "&scriptType=groovy&commit=false";

        Request request = new Request.Builder()
                .url(config.getHacUrl())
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

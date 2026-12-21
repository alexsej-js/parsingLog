package com.komus.loganalyzer.web;

import com.komus.loganalyzer.config.AppConfig;
import com.komus.loganalyzer.config.HacCredentials;
import com.komus.loganalyzer.config.KibanaConfig;
import com.komus.loganalyzer.kibana.KibanaClient;
import com.komus.loganalyzer.kibana.OmsLookup;
import com.komus.loganalyzer.config.StandCatalog;
import com.komus.loganalyzer.service.LogAnalysisResult;
import com.komus.loganalyzer.service.LogAnalysisService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * Local-only web UI (127.0.0.1). HAC credentials come from server-side
 * config ({@link HacCredentials}); the browser never sends or stores them.
 * SSL verification stays on unless enabled at process launch via {@code --insecure}
 * (there is deliberately no trust-all checkbox in the UI).
 */
public final class LocalLogServer {

    public static final int DEFAULT_PORT = 18087;
    public static final int MAX_TAIL = 50000;
    public static final int DEFAULT_UI_TAIL = 5000;

    private final StandCatalog catalog;
    private final boolean insecureSsl;
    private final HacCredentials fixedCredentials;
    private final KibanaConfig fixedKibana;
    private final SessionStore sessions = new SessionStore();
    private final LogAnalysisService service = new LogAnalysisService();
    private HttpServer server;

    public LocalLogServer(StandCatalog catalog, boolean insecureSsl) {
        this(catalog, insecureSsl, null, null);
    }

    LocalLogServer(StandCatalog catalog, boolean insecureSsl, HacCredentials fixedCredentials) {
        this(catalog, insecureSsl, fixedCredentials, null);
    }

    LocalLogServer(StandCatalog catalog, boolean insecureSsl, HacCredentials fixedCredentials,
                   KibanaConfig fixedKibana) {
        this.catalog = catalog;
        this.insecureSsl = insecureSsl;
        this.fixedCredentials = fixedCredentials;
        this.fixedKibana = fixedKibana;
    }

    private KibanaConfig kibanaConfig() {
        return fixedKibana != null ? fixedKibana : KibanaConfig.resolve();
    }

    private HacCredentials credentials() {
        return fixedCredentials != null ? fixedCredentials : HacCredentials.resolve();
    }

    public static void main(String[] args) throws Exception {
        int port = DEFAULT_PORT;
        boolean insecure = false;
        for (int i = 0; i < args.length; i++) {
            if ("--port".equals(args[i]) && i + 1 < args.length) {
                port = Integer.parseInt(args[++i]);
            } else if ("--insecure".equals(args[i])) {
                insecure = true;
            } else if ("--help".equals(args[i]) || "-h".equals(args[i])) {
                System.out.println("Usage: java -jar log-analyzer.jar --web [--port 18087] [--insecure]");
                return;
            }
        }
        if (!insecure) {
            insecure = Boolean.parseBoolean(System.getProperty("http.insecure.ssl", "false"))
                    || Boolean.parseBoolean(System.getenv().getOrDefault("HTTP_INSECURE_SSL", "false"));
        }
        LocalLogServer app = new LocalLogServer(StandCatalog.defaults(), insecure);
        app.start(port);
        System.out.println("Hybris Log Analyzer (web) запущен: http://127.0.0.1:" + app.getPort() + "/");
        System.out.println("Остановка: Ctrl+C. Сервер слушает только 127.0.0.1.");
        if (insecure) {
            System.out.println("ВНИМАНИЕ: проверка SSL отключена при запуске (--insecure).");
        }
        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            @Override public void run() { app.stop(); }
        }));
        Object lock = new Object();
        synchronized (lock) {
            lock.wait();
        }
    }

    public void start(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", new RootHandler());
        server.createContext("/parse", new ParseHandler());
        server.createContext("/oms-search", new OmsSearchHandler());
        server.createContext("/download", new DownloadHandler());
        server.createContext("/download-raw", new RawDownloadHandler());
        server.createContext("/logout", new LogoutHandler());
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
    }

    public int getPort() {
        return server == null ? -1 : server.getAddress().getPort();
    }

    public void stop() {
        sessions.clearAll();
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    SessionStore sessions() {
        return sessions;
    }

    // ---- handlers ----

    private final class RootHandler implements HttpHandler {
        @Override public void handle(HttpExchange ex) throws IOException {
            if (!"GET".equals(ex.getRequestMethod())) { send(ex, 405, "text/plain; charset=utf-8", "Method Not Allowed"); return; }
            SessionStore.Session s = currentSession(ex);
            WebPageRenderer.FormState form = defaultForm();
            sendHtml(ex, WebPageRenderer.renderOms(catalog, form,
                    s == null ? null : s.getLastResult(),
                    s == null ? null : s.getOmsLookup(), null, null, insecureSsl));
        }
    }

    private final class ParseHandler implements HttpHandler {
        @Override public void handle(HttpExchange ex) throws IOException {
            if (!"POST".equals(ex.getRequestMethod())) { send(ex, 405, "text/plain; charset=utf-8", "Method Not Allowed"); return; }
            if (!secFetchAllowed(ex)) { send(ex, 403, "text/plain; charset=utf-8", "Forbidden: cross-site request"); return; }

            Map<String, String> p = parseForm(readBody(ex));
            WebPageRenderer.FormState form = new WebPageRenderer.FormState();
            form.stand = trim(p.get("stand"));
            form.tail = trim(p.get("tail"));
            form.date = trim(p.get("date"));
            form.includeErrors = p.containsKey("includeErrors");
            form.includeOrderCart = p.containsKey("includeOrderCart");

            SessionStore.Session session = currentSession(ex);
            HacCredentials creds = credentials();
            try {
                AppConfig config = buildConfig(form, creds);
                if (session == null) {
                    session = sessions.create();
                    setSessionCookie(ex, session.getId());
                }
                System.out.println("Запуск парсинга: стенд=" + config.getStandCode()
                        + ", tail=" + config.getTailLines()
                        + ", дата=" + config.getLogDate());
                LogAnalysisResult result = service.run(config, form.includeErrors, form.includeOrderCart);
                String fileName = "error_logs_" + LocalDateTime.now()
                        .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".txt";
                session.setLastResult(result, fileName);
                System.out.println("Готово: строк=" + result.getTotalLines()
                        + ", ошибок уникальных=" + result.getErrorGroups().size()
                        + ", заказы/корзины=" + result.getOrderCartLogs().size());
                sendHtml(ex, WebPageRenderer.renderOms(catalog, form, result,
                        session.getOmsLookup(), null, null, insecureSsl));
            } catch (Exception e) {
                String msg = humanError(e, creds.getPassword());
                System.out.println("Ошибка запуска (стенд=" + form.stand + "): " + msg);
                sendHtml(ex, WebPageRenderer.render(catalog, form,
                        session == null ? null : session.getLastResult(),
                        null, msg, null, insecureSsl));
            }
        }
    }

    private final class OmsSearchHandler implements HttpHandler {
        @Override public void handle(HttpExchange ex) throws IOException {
            if (!"POST".equals(ex.getRequestMethod())) { send(ex, 405, "text/plain; charset=utf-8", "Method Not Allowed"); return; }
            if (!secFetchAllowed(ex)) { send(ex, 403, "text/plain; charset=utf-8", "Forbidden: cross-site request"); return; }
            Map<String, String> p = parseForm(readBody(ex));
            String orderNumber = trim(p.get("omsOrder"));
            SessionStore.Session session = currentSession(ex);
            if (session == null) {
                session = sessions.create();
                setSessionCookie(ex, session.getId());
            }
            WebPageRenderer.FormState form = defaultForm();
            form.stand = trim(p.get("stand"));
            if (form.stand.isEmpty() || !catalog.contains(form.stand)) {
                form = defaultForm();
            }
            if (!orderNumber.matches("\\d{6,15}")) {
                sendHtml(ex, WebPageRenderer.renderOms(catalog, form, session.getLastResult(),
                        session.getOmsLookup(),
                        "Номер заказа ОМС должен быть числом из 6–15 цифр (пример: 5008174219). Запрос не отправлен.",
                        null, insecureSsl));
                return;
            }
            OmsLookup lookup;
            try {
                java.util.List<com.komus.loganalyzer.kibana.OmsHit> hits =
                        new KibanaClient(kibanaConfig()).searchOrder(orderNumber);
                lookup = OmsLookup.found(orderNumber, hits);
                System.out.println("Поиск ОМС " + orderNumber + " в Kibana: хитов=" + hits.size());
            } catch (KibanaClient.KibanaException e) {
                lookup = OmsLookup.failed(orderNumber, e.getMessage());
                System.out.println("Поиск ОМС " + orderNumber + " в Kibana не выполнен: " + e.getMessage());
            }
            session.setOmsLookup(lookup);
            sendHtml(ex, WebPageRenderer.renderOms(catalog, form, session.getLastResult(),
                    lookup, null, null, insecureSsl));
        }
    }

    private final class DownloadHandler implements HttpHandler {
        @Override public void handle(HttpExchange ex) throws IOException {
            if (!"GET".equals(ex.getRequestMethod())) { send(ex, 405, "text/plain; charset=utf-8", "Method Not Allowed"); return; }
            SessionStore.Session s = currentSession(ex);
            if (s == null || s.getLastResult() == null) {
                send(ex, 404, "text/plain; charset=utf-8", "Нет результата для скачивания. Сначала выполните парсинг.");
                return;
            }
            byte[] bytes = s.getLastResult().getReportText().getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
            ex.getResponseHeaders().set("Content-Disposition",
                    "attachment; filename=\"" + s.getReportFileName() + "\"");
            ex.sendResponseHeaders(200, bytes.length);
            OutputStream out = ex.getResponseBody();
            try { out.write(bytes); } finally { out.close(); }
        }
    }

    private final class RawDownloadHandler implements HttpHandler {
        @Override public void handle(HttpExchange ex) throws IOException {
            if (!"GET".equals(ex.getRequestMethod())) { send(ex, 405, "text/plain; charset=utf-8", "Method Not Allowed"); return; }
            SessionStore.Session s = currentSession(ex);
            if (s == null || s.getLastResult() == null || !s.getLastResult().hasRawLog()) {
                send(ex, 404, "text/plain; charset=utf-8",
                        "Исходный лог недоступен: сначала выполните забор лога в этой сессии.");
                return;
            }
            byte[] bytes = s.getLastResult().getRawLogText().getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
            ex.getResponseHeaders().set("Content-Disposition",
                    "attachment; filename=\"" + rawLogFileName(s.getLastResult()) + "\"");
            ex.sendResponseHeaders(200, bytes.length);
            OutputStream out = ex.getResponseBody();
            try { out.write(bytes); } finally { out.close(); }
        }
    }

    /** Meaningful, filename-safe name: stand + log date + tail. Never contains credentials. */
    static String rawLogFileName(LogAnalysisResult result) {
        String stand = result.getStandCode() == null ? "stand" : result.getStandCode();
        String safeStand = stand.replaceAll("[^A-Za-z0-9._-]", "_");
        return "raw_console_" + safeStand + "_" + result.getLogDate()
                + "_tail" + result.getTailLines() + ".log";
    }

    private final class LogoutHandler implements HttpHandler {
        @Override public void handle(HttpExchange ex) throws IOException {
            if (!"POST".equals(ex.getRequestMethod())) { send(ex, 405, "text/plain; charset=utf-8", "Method Not Allowed"); return; }
            if (!secFetchAllowed(ex)) { send(ex, 403, "text/plain; charset=utf-8", "Forbidden: cross-site request"); return; }
            String id = cookieValue(ex, "LOGSESSID");
            sessions.remove(id);
            ex.getResponseHeaders().add("Set-Cookie", "LOGSESSID=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0");
            sendHtml(ex, WebPageRenderer.render(catalog, defaultForm(), null, null, null,
                    "Сессия очищена: результат удалён из памяти.", insecureSsl));
        }
    }

    // ---- helpers ----

    AppConfig buildConfig(WebPageRenderer.FormState form, HacCredentials creds) {
        if (form.stand.isEmpty() || !catalog.contains(form.stand)) {
            throw new IllegalArgumentException("Выберите стенд из списка.");
        }
        if (creds == null || !creds.isComplete()) {
            throw new IllegalArgumentException(
                    creds == null ? new HacCredentials("", "").missingMessage() : creds.missingMessage());
        }
        int tail;
        try {
            tail = Integer.parseInt(form.tail);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Число строк (tail) должно быть целым числом.");
        }
        if (tail <= 0 || tail > MAX_TAIL) {
            throw new IllegalArgumentException("Число строк (tail) должно быть от 1 до " + MAX_TAIL + ".");
        }
        if (!form.includeErrors && !form.includeOrderCart) {
            throw new IllegalArgumentException("Включите хотя бы один фильтр: «Ошибки» или «Заказы и корзины».");
        }
        String logDate = toLogDate(form.date);
        AppConfig config = AppConfig.builder()
                .standCode(form.stand)
                .hacUrl(catalog.resolveHacUrl(form.stand))
                .hacUrls(catalog.resolveHacUrls(form.stand))
                .username(creds.getUsername())
                .password(creds.getPassword())
                .tailLines(tail)
                .logDate(logDate)
                .insecureSsl(insecureSsl)
                .openReport(false)
                .build();
        config.validate();
        return config;
    }

    static String toLogDate(String uiDate) {
        String d = uiDate == null ? "" : uiDate.trim();
        if (d.isEmpty()) {
            return LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        }
        try {
            if (d.matches("\\d{4}-\\d{2}-\\d{2}")) {
                return LocalDate.parse(d, DateTimeFormatter.ofPattern("yyyy-MM-dd"))
                        .format(DateTimeFormatter.ofPattern("yyyyMMdd"));
            }
            LocalDate.parse(d, DateTimeFormatter.ofPattern("yyyyMMdd"));
            return d;
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Дата лога должна быть в формате yyyy-MM-dd.");
        }
    }

    /** Human-readable, credential-free error text for the UI. */
    static String humanError(Throwable e, String password) {
        String raw = collectMessages(e);
        String msg = sanitize(raw, password);
        if (msg.contains("Все ноды стенда недоступны")) {
            return truncate(msg, 500);
        }
        if (msg.contains("HAC HTTP 401") || msg.contains("HAC HTTP 403")) {
            return "HAC отклонил вход (401/403). Проверьте логин и пароль в локальном config.properties, "
                    + "а также право учётки на /hac/console/scripting/execute на выбранном стенде.";
        }
        if (msg.contains("PKIX path building failed") || msg.contains("unable to find valid certification path")) {
            return "JVM не доверяет SSL-сертификату стенда. Запрос остановлен, проверка SSL не отключена. "
                    + "Установите корпоративный CA в truststore JVM при запуске приложения "
                    + "(-Djavax.net.ssl.trustStore=<путь> -Djavax.net.ssl.trustStorePassword=<пароль>).";
        }
        if (msg.contains("outputText is empty")) {
            return "Лог за выбранную дату пуст или отсутствует на стенде: HAC вернул пустой результат. "
                    + "Проверьте дату.";
        }
        if (msg.contains("Empty response from HAC")) {
            return "HAC вернул пустой ответ. Попробуйте позже или уменьшите число строк (tail).";
        }
        if (msg.contains("Response is not JSON")) {
            return "HAC вернул ответ не в формате JSON (возможно, страница входа). Проверьте доступность стенда и права учётки.";
        }
        IllegalArgumentException iae = findIae(e);
        if (iae != null) {
            return sanitize(iae.getMessage(), password);
        }
        return "Не удалось получить лог: " + truncate(msg, 300);
    }

    private static IllegalArgumentException findIae(Throwable e) {
        while (e != null) {
            if (e instanceof IllegalArgumentException) {
                return (IllegalArgumentException) e;
            }
            e = e.getCause();
        }
        return null;
    }

    private static String collectMessages(Throwable e) {
        StringBuilder sb = new StringBuilder();
        while (e != null) {
            if (e.getMessage() != null) {
                if (sb.length() > 0) { sb.append(' '); }
                sb.append(e.getMessage());
            }
            e = e.getCause();
        }
        return sb.toString();
    }

    static String sanitize(String text, String password) {
        if (text == null) {
            return "";
        }
        String out = text;
        if (password != null && !password.isEmpty()) {
            out = out.replace(password, "***");
        }
        return out;
    }

    private static String truncate(String v, int max) {
        return v.length() <= max ? v : v.substring(0, max);
    }

    static boolean secFetchAllowed(HttpExchange ex) {
        String v = ex.getRequestHeaders().getFirst("Sec-Fetch-Site");
        return v == null || "same-origin".equals(v) || "none".equals(v);
    }

    private WebPageRenderer.FormState defaultForm() {
        WebPageRenderer.FormState f = new WebPageRenderer.FormState();
        f.tail = String.valueOf(DEFAULT_UI_TAIL);
        f.date = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
        return f;
    }

    private SessionStore.Session currentSession(HttpExchange ex) {
        return sessions.getValid(cookieValue(ex, "LOGSESSID"));
    }

    private static String cookieValue(HttpExchange ex, String name) {
        String header = ex.getRequestHeaders().getFirst("Cookie");
        if (header == null) {
            return null;
        }
        for (String part : header.split(";")) {
            String p = part.trim();
            if (p.startsWith(name + "=")) {
                return p.substring(name.length() + 1);
            }
        }
        return null;
    }

    private static void setSessionCookie(HttpExchange ex, String id) {
        ex.getResponseHeaders().add("Set-Cookie",
                "LOGSESSID=" + id + "; Path=/; HttpOnly; SameSite=Strict");
    }

    private static String readBody(HttpExchange ex) throws IOException {
        InputStream in = ex.getRequestBody();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int n;
        while ((n = in.read(chunk)) != -1) {
            buf.write(chunk, 0, n);
        }
        return new String(buf.toByteArray(), StandardCharsets.UTF_8);
    }

    static Map<String, String> parseForm(String body) throws IOException {
        Map<String, String> map = new HashMap<String, String>();
        if (body == null || body.isEmpty()) {
            return map;
        }
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            String k = eq < 0 ? pair : pair.substring(0, eq);
            String v = eq < 0 ? "" : pair.substring(eq + 1);
            map.put(URLDecoder.decode(k, "UTF-8"), URLDecoder.decode(v, "UTF-8"));
        }
        return map;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static void sendHtml(HttpExchange ex, String html) throws IOException {
        send(ex, 200, "text/html; charset=utf-8", html);
    }

    private static void send(HttpExchange ex, int code, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(code, bytes.length);
        OutputStream out = ex.getResponseBody();
        try { out.write(bytes); } finally { out.close(); }
    }
}

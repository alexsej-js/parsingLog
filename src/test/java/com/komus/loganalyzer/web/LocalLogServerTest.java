package com.komus.loganalyzer.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.komus.loganalyzer.config.HacCredentials;
import com.komus.loganalyzer.config.KibanaConfig;
import com.komus.loganalyzer.config.StandCatalog;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalLogServerTest {

    private static final String PASSWORD = "topsecret-value";
    private static final String LOG = String.join("\n",
            "ERROR | hybris | http-8080 | 2026-08-04 12:00:01.123 | Something failed",
            "INFO | OrderFacade | http-8080 | 2026-08-04 12:00:03.123 | order 204961996 placed");

    private static final String PIM_TEXT = "PIM-LINE-1 integration ok\nPIM-LINE-2 order exported";

    private HttpServer stub;
    private LocalLogServer app;
    private volatile int stubMode; // 0 ok, 1 unauthorized, 2 empty, 3 stacktrace
    private volatile int pimMode; // 0 ok, 1 http 500, 2 empty

    @BeforeEach
    void setUp() throws Exception {
        stubMode = 0;
        pimMode = 0;
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/hac/console/scripting/execute", new HttpHandler() {
            @Override public void handle(HttpExchange ex) throws IOException {
                String requestBody = readBodyText(ex);
                ObjectMapper mapper = new ObjectMapper();
                ObjectNode json = mapper.createObjectNode();
                int code = 200;
                if (requestBody.contains("pim-")) {
                    if (pimMode == 1) {
                        code = 500;
                        json.put("outputText", "");
                    } else if (pimMode == 2) {
                        json.put("outputText", "");
                    } else {
                        json.put("outputText", PIM_TEXT);
                    }
                    byte[] pimBytes = mapper.writeValueAsBytes(json);
                    ex.getResponseHeaders().set("Content-Type", "application/json");
                    ex.sendResponseHeaders(code, pimBytes.length);
                    OutputStream pimOut = ex.getResponseBody();
                    try { pimOut.write(pimBytes); } finally { pimOut.close(); }
                    return;
                }
                if (stubMode == 1) {
                    code = 401;
                    json.put("outputText", "");
                } else if (stubMode == 2) {
                    json.put("outputText", "");
                } else if (stubMode == 3) {
                    json.put("outputText", "");
                    json.put("stacktraceText", "Groovy boom");
                } else {
                    json.put("outputText", LOG);
                }
                byte[] bytes = mapper.writeValueAsBytes(json);
                ex.getResponseHeaders().set("Content-Type", "application/json");
                ex.sendResponseHeaders(code, bytes.length);
                OutputStream out = ex.getResponseBody();
                try { out.write(bytes); } finally { out.close(); }
            }
        });
        stub.start();

        Map<String, String> stands = new LinkedHashMap<String, String>();
        stands.put("TEST", "http://127.0.0.1:" + stub.getAddress().getPort());
        app = new LocalLogServer(new StandCatalog(stands), false,
                new HacCredentials("alice", PASSWORD));
        app.start(0);
    }

    @AfterEach
    void tearDown() {
        if (app != null) { app.stop(); }
        if (stub != null) { stub.stop(0); }
    }

    @Test
    void fullFlowParseDownloadLogoutWithoutPasswordLeak() throws Exception {
        Resp form = http("GET", "/", null, null, null);
        assertEquals(200, form.code);
        assertFalse(form.body.contains("type=\"password\""));
        assertFalse(form.body.contains("name=\"username\""));
        assertTrue(form.body.contains("TEST"));

        Resp parsed = http("POST", "/parse", formBody(PASSWORD), null, null);
        assertEquals(200, parsed.code);
        assertTrue(parsed.body.contains("Всего строк"));
        assertTrue(parsed.body.contains("204961996"));
        assertFalse(parsed.body.contains(PASSWORD));
        assertTrue(header(parsed, "Set-Cookie").contains("HttpOnly"), header(parsed, "Set-Cookie"));
        String cookie = cookieOf(parsed);

        Resp download = http("GET", "/download", null, cookie, null);
        assertEquals(200, download.code);
        assertTrue(download.body.contains("=== ОШИБКИ ==="));
        assertFalse(download.body.contains(PASSWORD));
        assertTrue(header(download, "Content-Disposition").contains("error_logs_"));

        Resp logout = http("POST", "/logout", "", cookie, null);
        assertEquals(200, logout.code);
        Resp afterLogout = http("GET", "/download", null, cookie, null);
        assertEquals(404, afterLogout.code);
    }

    @Test
    void rawLogDownloadIsByteForByteAndSessionBound() throws Exception {
        // no session -> refusal
        Resp anon = http("GET", "/download-raw", null, null, null);
        assertEquals(404, anon.code);

        Resp parsed = http("POST", "/parse", formBody(PASSWORD), null, null);
        assertEquals(200, parsed.code);
        assertTrue(parsed.body.contains("Скачать исходный лог"));
        String cookie = cookieOf(parsed);

        Resp raw = http("GET", "/download-raw", null, cookie, null);
        assertEquals(200, raw.code);
        assertEquals(LOG, raw.body);
        assertFalse(raw.body.contains(PASSWORD));
        assertEquals("raw_console_TEST_20260804_tail100.log",
                filenameOf(header(raw, "Content-Disposition")));

        // file name is built from stand/date/tail only
        assertTrue(LocalLogServer.rawLogFileName(
                new com.komus.loganalyzer.service.LogAnalysisService().analyze(LOG,
                        com.komus.loganalyzer.config.AppConfig.builder()
                                .standCode("1.0").hacUrl("https://example/hac")
                                .username("u").password("p").tailLines(5000)
                                .logDate("20261217").build(), true, true))
                .equals("raw_console_1.0_20261217_tail5000.log"));

        http("POST", "/logout", "", cookie, null);
        Resp afterLogout = http("GET", "/download-raw", null, cookie, null);
        assertEquals(404, afterLogout.code);
    }

    private static String filenameOf(String contentDisposition) {
        int start = contentDisposition.indexOf("filename=\"");
        int end = contentDisposition.indexOf('"', start + 10);
        return contentDisposition.substring(start + 10, end);
    }

    @Test
    void omsFormIsInsideAccordionWithoutSeparateCard() throws Exception {
        String body = http("GET", "/", null, null, null).body;
        assertTrue(body.contains("Заказы ОМС"), body);
        assertTrue(body.contains("name=\"omsOrder\""));
        int section = body.indexOf("id=\"omsTitle\"");
        int form = body.indexOf("name=\"omsOrder\"");
        assertTrue(section >= 0 && form > section, "form must be inside the OMS accordion");
        assertFalse(body.contains("omsFormTitle"));
        assertTrue(body.contains("Введите номер заказа ОМС"));
    }

    @Test
    void omsSearchRendersHitsTableAndValidatesNumber() throws Exception {
        com.sun.net.httpserver.HttpServer kibana = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        final java.util.concurrent.atomic.AtomicInteger kibanaHits = new java.util.concurrent.atomic.AtomicInteger();
        kibana.createContext("/api/console/proxy", ex -> {
            kibanaHits.incrementAndGet();
            byte[] bytes = ("{\"hits\":{\"hits\":[{\"_source\":{\"@timestamp\":\"2026-12-17T10:00:02.000Z\","
                    + "\"xml.specificationNumber\":\"5008174219\",\"sourceSystem\":\"OMS\",\"original\":\"oms line\"}}]}}")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, bytes.length);
            java.io.OutputStream out = ex.getResponseBody();
            try { out.write(bytes); } finally { out.close(); }
        });
        kibana.start();
        LocalLogServer withKibana = new LocalLogServer(new StandCatalog(
                java.util.Collections.singletonMap("TEST", "http://127.0.0.1:" + stub.getAddress().getPort())),
                false, new HacCredentials("alice", PASSWORD),
                new KibanaConfig("http://127.0.0.1:" + kibana.getAddress().getPort(), "ku", "kp"));
        withKibana.start(0);
        try {
            Resp ok = http(withKibana, "POST", "/oms-search", "omsOrder=5008174219", null);
            assertEquals(200, ok.code);
            assertTrue(ok.body.contains("Заказы ОМС"));
            assertTrue(ok.body.contains("5008174219"));
            assertTrue(ok.body.contains("oms line"));
            assertEquals(1, kibanaHits.get());

            Resp bad = http(withKibana, "POST", "/oms-search", "omsOrder=abc", null);
            assertTrue(bad.body.contains("Номер заказа ОМС должен быть числом"));
            assertEquals(1, kibanaHits.get()); // invalid number never reaches Kibana
        } finally {
            withKibana.stop();
            kibana.stop(0);
        }
    }

    @Test
    void pimLogRendersInSeparateBlock() throws Exception {
        Resp r = http("POST", "/parse", formBody(PASSWORD), null, null);
        assertEquals(200, r.code);
        assertTrue(r.body.contains("Логи PIM"));
        assertTrue(r.body.contains("PIM-LINE-1 integration ok"));
        assertTrue(r.body.contains("Всего строк"));
        assertFalse(r.body.contains(PASSWORD));
    }

    @Test
    void pimFailureDoesNotBreakMainResult() throws Exception {
        pimMode = 1;
        Resp r = http("POST", "/parse", formBody(PASSWORD), null, null);
        assertEquals(200, r.code);
        assertTrue(r.body.contains("Всего строк"));
        assertTrue(r.body.contains("Не удалось получить PIM-лог"));
        assertFalse(r.body.contains(PASSWORD));
    }

    @Test
    void pimEmptyShowsCalmMessageNotFakeSuccess() throws Exception {
        pimMode = 2;
        Resp r = http("POST", "/parse", formBody(PASSWORD), null, null);
        assertEquals(200, r.code);
        assertTrue(r.body.contains("Всего строк"));
        assertTrue(r.body.contains("PIM-лог за выбранную дату пуст"));
        assertFalse(r.body.contains("PIM-LINE-1"));
    }

    @Test
    void unauthorizedShowsHumanErrorAndNoPassword() throws Exception {
        stubMode = 1;
        Resp r = http("POST", "/parse", formBody(PASSWORD), null, null);
        assertEquals(200, r.code);
        assertTrue(r.body.contains("401/403"));
        assertFalse(r.body.contains(PASSWORD));
    }

    @Test
    void emptyLogShowsCalmMessage() throws Exception {
        stubMode = 2;
        Resp r = http("POST", "/parse", formBody(PASSWORD), null, null);
        assertTrue(r.body.contains("Лог за выбранную дату пуст"));
        assertFalse(r.body.contains(PASSWORD));
    }

    @Test
    void hacScriptErrorIsShownTruncated() throws Exception {
        stubMode = 3;
        Resp r = http("POST", "/parse", formBody(PASSWORD), null, null);
        assertTrue(r.body.contains("HAC script error"));
        assertFalse(r.body.contains(PASSWORD));
    }

    @Test
    void crossSitePostIsRejected() throws Exception {
        // Raw socket: HttpURLConnection does not reliably forward Sec-Fetch-* headers.
        String body = formBody(PASSWORD);
        String request = "POST /parse HTTP/1.1\r\nHost: 127.0.0.1\r\n"
                + "Content-Type: application/x-www-form-urlencoded\r\n"
                + "Sec-Fetch-Site: cross-site\r\n"
                + "Content-Length: " + body.getBytes(StandardCharsets.UTF_8).length + "\r\n"
                + "Connection: close\r\n\r\n" + body;
        java.net.Socket socket = new java.net.Socket("127.0.0.1", app.getPort());
        try {
            OutputStream out = socket.getOutputStream();
            out.write(request.getBytes(StandardCharsets.UTF_8));
            out.flush();
            String response = new String(readAll(socket.getInputStream()), StandardCharsets.UTF_8);
            assertTrue(response.startsWith("HTTP/1.1 403"), response.substring(0, Math.min(40, response.length())));
        } finally {
            socket.close();
        }
    }

    @Test
    void bothFiltersOffIsValidationError() throws Exception {
        String body = "stand=TEST&tail=100&date=2026-08-04";
        Resp r = http("POST", "/parse", body, null, null);
        assertTrue(r.body.contains("хотя бы один фильтр"));
        assertFalse(r.body.contains(PASSWORD));
    }

    @Test
    void humanErrorMapsSslAndStripsPassword() {
        String ssl = LocalLogServer.humanError(
                new RuntimeException("PKIX path building failed for " + PASSWORD), PASSWORD);
        assertTrue(ssl.contains("truststore"));
        assertFalse(ssl.contains(PASSWORD));
        String auth = LocalLogServer.humanError(new java.io.IOException("HAC HTTP 401: denied"), PASSWORD);
        assertTrue(auth.contains("401/403"));
    }

    // ---- helpers ----

    private String formBody(String password) {
        // Credentials are NOT part of the form anymore: they come from server-side
        // config (injected above). A password field, if sent anyway, is ignored.
        return "stand=TEST&tail=100&date=2026-08-04&includeErrors=true&includeOrderCart=true";
    }

    @Test
    void missingCredentialsShowHumanConfigError() throws Exception {
        LocalLogServer noCreds = new LocalLogServer(new StandCatalog(
                java.util.Collections.singletonMap("TEST", "http://127.0.0.1:" + stub.getAddress().getPort())),
                false, new HacCredentials("", ""));
        noCreds.start(0);
        try {
            Resp r = http(noCreds, "POST", "/parse", formBody(""), null);
            assertEquals(200, r.code);
            assertTrue(r.body.contains("config.properties"), r.body);
            assertTrue(r.body.contains("HAC_USERNAME"));
            assertFalse(r.body.contains("type=\"password\""));
        } finally {
            noCreds.stop();
        }
    }

    private static String header(Resp r, String name) {
        for (Map.Entry<String, java.util.List<String>> e : r.headers.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) {
                return String.valueOf(e.getValue());
            }
        }
        return "";
    }

    private static String cookieOf(Resp r) {
        String v = header(r, "Set-Cookie");
        int semi = v.indexOf(';');
        String pair = (semi < 0 ? v : v.substring(0, semi)).replace("[", "").replace("]", "");
        return pair.trim();
    }

    private Resp http(LocalLogServer server, String method, String path, String body, String cookie)
            throws IOException {
        Resp r = http(method, path, body, cookie, null, server);
        return r;
    }

    private Resp http(String method, String path, String body, String cookie,
                      Map<String, String> extraHeaders) throws IOException {
        return http(method, path, body, cookie, extraHeaders, app);
    }

    private Resp http(String method, String path, String body, String cookie,
                      Map<String, String> extraHeaders, LocalLogServer server) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + server.getPort() + path).openConnection();
        c.setRequestMethod(method);
        c.setInstanceFollowRedirects(false);
        if (cookie != null) { c.setRequestProperty("Cookie", cookie); }
        if (extraHeaders != null) {
            for (Map.Entry<String, String> e : extraHeaders.entrySet()) {
                c.setRequestProperty(e.getKey(), e.getValue());
            }
        }
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            OutputStream out = c.getOutputStream();
            try { out.write(body.getBytes(StandardCharsets.UTF_8)); } finally { out.close(); }
        }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        Resp r = new Resp();
        r.code = code;
        r.body = in == null ? "" : new String(readAll(in), StandardCharsets.UTF_8);
        r.headers = c.getHeaderFields();
        return r;
    }

    private static String readBodyText(HttpExchange ex) throws IOException {
        return new String(readAll(ex.getRequestBody()), StandardCharsets.UTF_8);
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int n;
        try {
            while ((n = in.read(chunk)) != -1) { buf.write(chunk, 0, n); }
        } finally { in.close(); }
        return buf.toByteArray();
    }

    private static final class Resp {
        int code;
        String body;
        Map<String, java.util.List<String>> headers;
    }
}

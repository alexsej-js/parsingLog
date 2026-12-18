package com.komus.loganalyzer.kibana;

import com.komus.loganalyzer.config.KibanaConfig;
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
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KibanaClientTest {

    private HttpServer stub;
    private final AtomicReference<String> auth = new AtomicReference<String>();
    private final AtomicReference<String> xsrf = new AtomicReference<String>();
    private final AtomicReference<String> body = new AtomicReference<String>();
    private volatile int mode; // 0 ok, 1 unauthorized, 2 varied shapes

    private static final String HITS = "{\"hits\":{\"hits\":["
            + "{\"_source\":{\"@timestamp\":\"2026-12-17T10:00:02.000Z\",\"xml.specificationNumber\":\"5008174219\","
            + "\"sourceSystem\":\"OMS\",\"original\":\"second line\"}},"
            + "{\"_source\":{\"@timestamp\":\"2026-12-17T09:00:01.000Z\",\"xml\":{\"specificationNumber\":\"5008174219\"},"
            + "\"sourceSystem\":\"OMS\",\"original\":\"first line\"}}]}}";

    private static final String HITS2 = "{\"hits\":{\"hits\":["
            + "{\"_source\":{\"@timestamp\":\"2026-12-17T10:00:01.000Z\","
            + "\"xml\":\"<order><specificationNumber>5001111111</specificationNumber></order>\",\"sourceSystem\":\"OMS\"}},"
            + "{\"_source\":{\"@timestamp\":\"2026-12-17T10:00:02.000Z\","
            + "\"payload\":{\"order\":{\"specificationNumber\":\"5002222222\"}}}},"
            + "{\"_source\":{\"@timestamp\":\"2026-12-17T10:00:03.000Z\","
            + "\"original\":\"msg <ns:specificationNumber>5003333333</ns:specificationNumber> end\"}},"
            + "{\"_source\":{\"@timestamp\":\"2026-12-17T10:00:04.000Z\","
            + "\"xml\":{\"specificationNumber\":5004444444}}},"
            + "{\"_source\":{\"@timestamp\":\"2026-12-17T10:00:05.000Z\",\"xml.specificationNumber\":\"5005555555\","
            + "\"original\":\"<specificationNumber>9999999999</specificationNumber>\",\"meta\":{\"sourceSystem\":\"Hybris\"}}}"
            + "]}}";

    @BeforeEach
    void setUp() throws Exception {
        mode = 0;
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/api/console/proxy", new HttpHandler() {
            @Override public void handle(HttpExchange ex) throws IOException {
                auth.set(ex.getRequestHeaders().getFirst("Authorization"));
                xsrf.set(ex.getRequestHeaders().getFirst("kbn-xsrf"));
                body.set(new String(readAll(ex.getRequestBody()), StandardCharsets.UTF_8));
                byte[] bytes = (mode == 1 ? "{}" : mode == 2 ? HITS2 : HITS).getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().set("Content-Type", "application/json");
                ex.sendResponseHeaders(mode == 1 ? 401 : 200, bytes.length);
                OutputStream out = ex.getResponseBody();
                try { out.write(bytes); } finally { out.close(); }
            }
        });
        stub.start();
    }

    @AfterEach
    void tearDown() {
        if (stub != null) { stub.stop(0); }
    }

    private KibanaClient client() {
        return new KibanaClient(new KibanaConfig(
                "http://127.0.0.1:" + stub.getAddress().getPort(), "kibUser", "kibPass"));
    }

    @Test
    void searchesWithBasicAuthXsrfAndOrderNumber() throws Exception {
        List<OmsHit> hits = client().searchOrder("5008174219");
        assertEquals(2, hits.size());
        assertEquals("Basic a2liVXNlcjpraWJQYXNz", auth.get()); // kibUser:kibPass
        assertEquals("true", xsrf.get());
        assertTrue(body.get().contains("5008174219"));
        assertTrue(body.get().contains("imk-integration") || body.get().contains("xml.specificationNumber"));
        // Response order (Elasticsearch sorts @timestamp desc) is preserved; nested fields parsed too.
        assertEquals("second line", hits.get(0).getOriginal());
        assertEquals("5008174219", hits.get(1).getSpecificationNumber());
        assertEquals("OMS", hits.get(0).getSourceSystem());
    }

    @Test
    void variedSourceShapesStillYieldNumberAndSource() throws Exception {
        mode = 2;
        List<OmsHit> hits = client().searchOrder("5001111111");
        assertEquals(5, hits.size());
        assertEquals("5001111111", hits.get(0).getSpecificationNumber()); // xml as XML string
        assertEquals("5002222222", hits.get(1).getSpecificationNumber()); // deep nested key
        assertEquals("5003333333", hits.get(2).getSpecificationNumber()); // only in original (namespaced tag)
        assertEquals("5004444444", hits.get(3).getSpecificationNumber()); // numeric JSON value
        assertEquals("5005555555", hits.get(4).getSpecificationNumber()); // exact field beats original tag
        assertEquals("Hybris", hits.get(4).getSourceSystem());            // sourceSystem not at root
    }

    @Test
    void unauthorizedIsHumanErrorWithoutPassword() {
        mode = 1;
        KibanaClient.KibanaException e = assertThrows(KibanaClient.KibanaException.class,
                () -> client().searchOrder("5008174219"));
        assertTrue(e.getMessage().contains("401"));
        assertTrue(e.getMessage().contains("config.properties"));
        assertFalse(e.getMessage().contains("kibPass"));
    }

    @Test
    void missingCredentialsFailBeforeAnyRequest() {
        KibanaClient c = new KibanaClient(new KibanaConfig("http://127.0.0.1:1", "", ""));
        KibanaClient.KibanaException e = assertThrows(KibanaClient.KibanaException.class,
                () -> c.searchOrder("5008174219"));
        assertTrue(e.getMessage().contains("config.properties"));
        assertTrue(e.getMessage().contains("KIBANA_USERNAME"));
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
}

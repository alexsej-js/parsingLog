package com.komus.loganalyzer.service;

import com.komus.loganalyzer.config.AppConfig;
import com.komus.loganalyzer.parser.LogParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogAnalysisServiceMultiNodeTest {

    private static final class StubNode {
        final HttpServer server;
        volatile boolean fail;
        volatile String consoleText = "";
        volatile String pimText = "";
        final AtomicInteger pimHits = new AtomicInteger();

        StubNode() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/hac/console/scripting/execute", ex -> {
                String body = URLDecoder.decode(readAll(ex.getRequestBody()), "UTF-8");
                byte[] bytes;
                int code = 200;
                if (fail) {
                    code = 500;
                    bytes = "{\"outputText\":\"\"}".getBytes(StandardCharsets.UTF_8);
                } else if (body.contains("console-")) {
                    bytes = json(consoleText);
                } else {
                    pimHits.incrementAndGet();
                    bytes = json(pimText);
                }
                ex.getResponseHeaders().set("Content-Type", "application/json");
                ex.sendResponseHeaders(code, bytes.length);
                OutputStream out = ex.getResponseBody();
                try { out.write(bytes); } finally { out.close(); }
            });
            server.start();
        }

        String hacUrl() {
            return "http://127.0.0.1:" + server.getAddress().getPort()
                    + "/hac/console/scripting/execute";
        }

        void stop() { server.stop(0); }

        private static byte[] json(String outputText) throws IOException {
            com.fasterxml.jackson.databind.node.ObjectNode node =
                    new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
            node.put("outputText", outputText);
            return new com.fasterxml.jackson.databind.ObjectMapper()
                    .writeValueAsBytes(node);
        }

        private static String readAll(InputStream in) throws IOException {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int n;
            try {
                while ((n = in.read(chunk)) != -1) { buf.write(chunk, 0, n); }
            } finally { in.close(); }
            return new String(buf.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private final List<StubNode> nodes = new ArrayList<StubNode>();

    @AfterEach
    void tearDown() {
        for (StubNode n : nodes) { n.stop(); }
        nodes.clear();
    }

    private List<StubNode> fourNodes() throws IOException {
        return nodes(4);
    }

    private List<StubNode> nodes(int count) throws IOException {
        for (int i = 0; i < count; i++) {
            nodes.add(new StubNode());
        }
        return nodes;
    }

    private AppConfig config() {
        List<String> urls = new ArrayList<String>();
        for (StubNode n : nodes) {
            urls.add(n.hacUrl());
        }
        return AppConfig.builder().standCode("1.0").hacUrls(urls)
                .username("user").password("secret").tailLines(100).logDate("20261217")
                .build();
    }

    private static int parsedLines(String text) {
        return new LogParser().parse(text).size();
    }

    @Test
    void gluesNodesInOrderMergesDuplicatesSeparatorsStayOutOfParsing() throws Exception {
        fourNodes();
        String t1 = "ERROR | svc | t | 2026-12-17 10:00:01.000 | Boom one\n\tat com.x.Foo.bar(Foo.java:1)\nINFO | svc | t | 2026-12-17 10:00:02.000 | node1 tail line";
        String t2 = "ERROR | svc | t | 2026-12-17 10:01:01.000 | Boom two";
        String t3 = "ERROR | svc | t | 2026-12-17 10:02:01.000 | Boom one";
        String t4 = "INFO | svc | t | 2026-12-17 10:03:01.000 | all quiet";
        nodes.get(0).consoleText = t1;
        nodes.get(1).consoleText = t2;
        nodes.get(2).consoleText = t3;
        nodes.get(3).consoleText = t4;
        nodes.get(0).pimText = "pim from node one";

        LogAnalysisResult r = new LogAnalysisService().run(config(), true, true);
        assertEquals(4, r.getNodeResults().size());
        for (LogAnalysisResult.NodeInfo info : r.getNodeResults()) {
            assertTrue(info.isOk(), info.getLabel());
        }
        // Raw: glued in node order with separators.
        String raw = r.getRawLogText();
        int s1 = raw.indexOf("===== нода 1");
        int s2 = raw.indexOf("===== нода 2");
        int s3 = raw.indexOf("===== нода 3");
        int s4 = raw.indexOf("===== нода 4");
        assertTrue(0 <= s1 && s1 < s2 && s2 < s3 && s3 < s4, raw);
        // Separators never parsed: totals are exactly the per-node parsed sums.
        assertEquals(parsedLines(t1) + parsedLines(t2) + parsedLines(t3) + parsedLines(t4),
                r.getTotalLines());
        // Same error on nodes 1 and 3 merges into one group of 2; node-local stacks stay apart.
        assertEquals(3, r.getErrorOccurrences());
        assertEquals(2, r.getErrorGroups().size());
        boolean merged = false;
        for (com.komus.loganalyzer.model.ErrorGroup g : r.getErrorGroups()) {
            String context = g.getContextLines().toString();
            // Stack traces never leak across nodes into another node's incident.
            assertFalse(context.contains("node1 tail line"), context);
            if (g.getRepresentative().getMessage().contains("Boom one")) {
                merged = g.getCount() == 2;
                assertFalse(context.contains("Boom two"), context);
            }
            if (g.getRepresentative().getMessage().contains("Boom two")) {
                assertFalse(context.contains("com.x.Foo"), context);
            }
        }
        assertTrue(merged);
        assertTrue(r.getReportText().contains("=== НОДЫ СТЕНДА ==="));
    }

    @Test
    void oneNodeDownStillReturnsResultWithFailedNodeListed() throws Exception {
        fourNodes();
        nodes.get(0).consoleText = "ERROR | svc | t | 2026-12-17 10:00:01.000 | Boom one";
        nodes.get(1).consoleText = "INFO | svc | t | 2026-12-17 10:00:02.000 | fine";
        nodes.get(2).fail = true;
        nodes.get(3).consoleText = "INFO | svc | t | 2026-12-17 10:00:03.000 | fine too";
        nodes.get(0).pimText = "pim text";

        LogAnalysisResult r = new LogAnalysisService().run(config(), true, true);
        assertEquals(4, r.getNodeResults().size());
        assertTrue(r.getNodeResults().get(0).isOk());
        assertFalse(r.getNodeResults().get(2).isOk());
        assertTrue(r.getNodeResults().get(2).getError().contains("500"),
                r.getNodeResults().get(2).getError());
        assertEquals(1, r.getErrorOccurrences());
        assertTrue(r.getReportText().contains("ОШИБКА"));
    }

    @Test
    void allNodesDownIsHumanError() throws Exception {
        fourNodes();
        for (StubNode n : nodes) {
            n.fail = true;
        }
        IOException e = assertThrows(IOException.class,
                () -> new LogAnalysisService().run(config(), true, true));
        assertTrue(e.getMessage().contains("Все ноды стенда недоступны"), e.getMessage());
        assertTrue(e.getMessage().contains("нода 1"), e.getMessage());
        assertTrue(e.getMessage().contains("нода 4"), e.getMessage());
    }

    @Test
    void fourNodeStage2ShapeGluesWithPartialFailure() throws Exception {
        // Stage2 shape: 4 nodes, second one down.
        nodes(4);
        nodes.get(0).consoleText = "ERROR | svc | t | 2026-12-17 10:00:01.000 | Boom one";
        nodes.get(1).fail = true;
        nodes.get(2).consoleText = "ERROR | svc | t | 2026-12-17 10:02:01.000 | Boom one";
        nodes.get(3).consoleText = "INFO | svc | t | 2026-12-17 10:03:01.000 | all quiet";
        nodes.get(0).pimText = "pim text";

        LogAnalysisResult r = new LogAnalysisService().run(config(), true, true);
        assertEquals(4, r.getNodeResults().size());
        assertTrue(r.getNodeResults().get(0).isOk());
        assertFalse(r.getNodeResults().get(1).isOk());
        assertTrue(r.getNodeResults().get(2).isOk());
        assertTrue(r.getNodeResults().get(3).isOk());
        assertEquals(2, r.getErrorOccurrences());
        assertEquals(1, r.getErrorGroups().size());
        assertEquals(2, r.getErrorGroups().get(0).getCount()); // merged across nodes 1 and 3
        String raw = r.getRawLogText();
        assertTrue(raw.indexOf("===== нода 1") < raw.indexOf("===== нода 3"), raw);
        assertTrue(raw.indexOf("===== нода 3") < raw.indexOf("===== нода 4"), raw);
        assertFalse(raw.contains("===== нода 2")); // failed node contributes no section
        assertEquals(1, nodes.get(0).pimHits.get());
        assertEquals(0, nodes.get(2).pimHits.get());
    }

    @Test
    void pimIsFetchedFromFirstNodeOnly() throws Exception {
        fourNodes();
        for (StubNode n : nodes) {
            n.consoleText = "INFO | svc | t | 2026-12-17 10:00:01.000 | ok";
            n.pimText = "pim text";
        }
        LogAnalysisResult r = new LogAnalysisService().run(config(), true, true);
        assertEquals(1, nodes.get(0).pimHits.get());
        assertEquals(0, nodes.get(1).pimHits.get());
        assertEquals(0, nodes.get(2).pimHits.get());
        assertEquals(0, nodes.get(3).pimHits.get());
        assertTrue(r.getPimNodeLabel().contains("нода 1"), r.getPimNodeLabel());
        assertTrue(r.hasPimLog());
    }
}

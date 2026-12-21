package com.komus.loganalyzer.service;

import com.komus.loganalyzer.client.HacLogClient;
import com.komus.loganalyzer.config.AppConfig;
import com.komus.loganalyzer.filter.ErrorFilter;
import com.komus.loganalyzer.filter.OrderCartFilter;
import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.LogEntry;
import com.komus.loganalyzer.model.OrderCartLogEntry;
import com.komus.loganalyzer.output.ErrorReportWriter;
import com.komus.loganalyzer.parser.LogParser;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

/**
 * Reusable analysis pipeline shared by the CLI and the local web UI:
 * fetch (in {@link #run}) -> parse -> filter -> report text.
 * Pure text analysis lives in {@link #analyze} so it is testable without network.
 */
public final class LogAnalysisService {

    /** Full pipeline: fetches the log from HAC with the given config, then analyzes it. */
    public LogAnalysisResult run(AppConfig config) throws IOException {
        return run(config, true, true);
    }

    public LogAnalysisResult run(AppConfig config, boolean includeErrors, boolean includeOrderCart)
            throws IOException {
        config.validate();
        java.util.List<String> nodeUrls = config.getHacUrls();
        if (nodeUrls.size() > 1) {
            return runMultiNode(config, nodeUrls, includeErrors, includeOrderCart);
        }
        HacLogClient client = new HacLogClient(config);
        String logText = client.fetchConsoleLog();
        LogAnalysisResult result = analyze(logText, config, includeErrors, includeOrderCart);
        // PIM is best-effort: its failure must not break the main result.
        try {
            String pimText = client.fetchPimLog();
            return result.withPim(pimText, "");
        } catch (Exception pimFailure) {
            return result.withPim("", humanMessage(pimFailure));
        }
    }

    private static String humanMessage(Exception e) {
        String message = e.getMessage();
        if (message == null || message.trim().isEmpty()) {
            message = e.getClass().getSimpleName();
        }
        return message.length() > 300 ? message.substring(0, 300) : message;
    }

    private static String nodeLabel(int index, String hacUrl) {
        String base = hacUrl == null ? "" : hacUrl;
        int hac = base.indexOf("/hac/");
        if (hac > 0) {
            base = base.substring(0, hac);
        }
        return "нода " + (index + 1) + " · " + base;
    }

    /** One node's console-log fetch outcome. */
    private static final class NodeFetch {
        final int index;
        final String label;
        final String text;
        final String error;

        NodeFetch(int index, String label, String text, String error) {
            this.index = index;
            this.label = label;
            this.text = text;
            this.error = error;
        }

        boolean ok() { return error == null; }
    }

    /**
     * Multi-node stand (Stage): fetch the console log from every node in
     * parallel (same tail/date/credentials), keep node order 1..n, parse each
     * node separately so stack traces never mix, then aggregate. Nodes that
     * fail are reported in the result; only when ALL nodes fail is the run an
     * error. PIM is taken from the first node only.
     */
    private LogAnalysisResult runMultiNode(final AppConfig config, final java.util.List<String> nodeUrls,
                                           boolean includeErrors, boolean includeOrderCart)
            throws IOException {
        final HacLogClient client = new HacLogClient(config);
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(nodeUrls.size());
        java.util.List<NodeFetch> fetched = new java.util.ArrayList<NodeFetch>();
        try {
            java.util.List<java.util.concurrent.Future<NodeFetch>> futures =
                    new java.util.ArrayList<java.util.concurrent.Future<NodeFetch>>();
            for (int i = 0; i < nodeUrls.size(); i++) {
                final int index = i;
                final String url = nodeUrls.get(i);
                futures.add(pool.submit(new java.util.concurrent.Callable<NodeFetch>() {
                    @Override public NodeFetch call() {
                        try {
                            return new NodeFetch(index, nodeLabel(index, url),
                                    client.fetchConsoleLog(url), null);
                        } catch (Exception e) {
                            return new NodeFetch(index, nodeLabel(index, url),
                                    null, humanMessage(e));
                        }
                    }
                }));
            }
            for (java.util.concurrent.Future<NodeFetch> f : futures) {
                try {
                    fetched.add(f.get());
                } catch (Exception e) {
                    fetched.add(new NodeFetch(fetched.size(),
                            nodeLabel(fetched.size(), nodeUrls.get(fetched.size())),
                            null, humanMessage(
                                    e instanceof java.util.concurrent.ExecutionException
                                            && e.getCause() instanceof Exception
                                            ? (Exception) e.getCause() : e)));
                }
            }
        } finally {
            pool.shutdown();
        }

        java.util.List<NodeFetch> alive = new java.util.ArrayList<NodeFetch>();
        for (NodeFetch nf : fetched) {
            if (nf.ok()) {
                alive.add(nf);
            }
        }
        if (alive.isEmpty()) {
            StringBuilder sb = new StringBuilder("Все ноды стенда недоступны (")
                    .append(fetched.size()).append("):");
            for (NodeFetch nf : fetched) {
                sb.append(' ').append(nf.label).append(" — ").append(nf.error).append(';');
            }
            throw new IOException(sb.toString());
        }

        LogAnalysisResult result = analyzeNodes(fetched, alive, config, includeErrors, includeOrderCart);
        // PIM only from the first node, never multiplied across nodes.
        String pimLabel = nodeLabel(0, nodeUrls.get(0));
        try {
            String pimText = client.fetchPimLog(nodeUrls.get(0));
            return result.withPim(pimText, "").withPimNode(pimLabel);
        } catch (Exception pimFailure) {
            return result.withPim("", humanMessage(pimFailure)).withPimNode(pimLabel);
        }
    }

    /**
     * Parses each alive node separately, aggregates counters and merges error
     * incidents across nodes through the usual grouping (same incident key =
     * one group). The raw log is glued with explicit per-node separators that
     * never reach the parser.
     */
    private LogAnalysisResult analyzeNodes(java.util.List<NodeFetch> fetched,
                                                java.util.List<NodeFetch> alive,
                                                AppConfig config,
                                                boolean includeErrors,
                                                boolean includeOrderCart) {
        LogParser parser = new LogParser();
        StringBuilder glued = new StringBuilder();
        java.util.List<LogAnalysisResult.NodeInfo> infos =
                new java.util.ArrayList<LogAnalysisResult.NodeInfo>();
        java.util.Map<Integer, Integer> linesByIndex = new java.util.HashMap<Integer, Integer>();
        java.util.List<com.komus.loganalyzer.model.LogIncident> allIncidents =
                new java.util.ArrayList<com.komus.loganalyzer.model.LogIncident>();
        java.util.List<OrderCartLogEntry> allOrderCart =
                new java.util.ArrayList<OrderCartLogEntry>();
        int totalLines = 0;
        int errorOccurrences = 0;

        for (NodeFetch nf : alive) {
            if (glued.length() > 0) {
                glued.append('\n');
            }
            glued.append("===== ").append(nf.label).append(" =====\n").append(nf.text);
            java.util.List<LogEntry> entries = parser.parse(nf.text);
            linesByIndex.put(Integer.valueOf(nf.index), Integer.valueOf(entries.size()));
            totalLines += entries.size();
            if (includeErrors) {
                java.util.List<com.komus.loganalyzer.model.LogIncident> incidents =
                        new ErrorFilter().findIncidents(entries);
                errorOccurrences += incidents.size();
                allIncidents.addAll(incidents);
            }
            if (includeOrderCart) {
                allOrderCart.addAll(new OrderCartFilter().findOrderCartLogs(entries));
            }
        }
        for (NodeFetch nf : fetched) {
            Integer lines = linesByIndex.get(Integer.valueOf(nf.index));
            infos.add(new LogAnalysisResult.NodeInfo(nf.index + 1, nf.label, nf.ok(),
                    lines == null ? 0 : lines.intValue(), nf.ok() ? "" : nf.error));
        }

        // Newest first across nodes: by head timestamp, then by line index.
        allIncidents.sort(new java.util.Comparator<com.komus.loganalyzer.model.LogIncident>() {
            @Override public int compare(com.komus.loganalyzer.model.LogIncident a,
                                         com.komus.loganalyzer.model.LogIncident b) {
                int byTime = b.getHead().getTimestamp().compareTo(a.getHead().getTimestamp());
                return byTime != 0 ? byTime
                        : Integer.compare(b.getHead().getIndex(), a.getHead().getIndex());
            }
        });
        java.util.List<ErrorGroup> groups = includeErrors
                ? new ErrorFilter().groupIncidents(allIncidents)
                : Collections.<ErrorGroup>emptyList();

        String report = new ErrorReportWriter().buildReport(
                config.getStandCode(), config.getHacUrl(), config.getLogDate(),
                config.getTailLines(), allOrderCart, groups);
        StringBuilder appendix = new StringBuilder(report);
        appendix.append("\n=== НОДЫ СТЕНДА ===\n");
        for (LogAnalysisResult.NodeInfo info : infos) {
            appendix.append(info.getLabel()).append(": ");
            if (info.isOk()) {
                appendix.append("строк ").append(info.getLines());
            } else {
                appendix.append("ОШИБКА ").append(info.getError());
            }
            appendix.append('\n');
        }

        LogAnalysisResult result = new LogAnalysisResult(
                config.getStandCode(), config.getHacUrl(), config.getLogDate(),
                config.getTailLines(), totalLines, errorOccurrences,
                groups, allOrderCart, appendix.toString(), glued.toString(),
                System.currentTimeMillis());
        return result.withNodes(infos);
    }

    /** Analyzes already-fetched log text; builds the same report the CLI writes to disk. */
    public LogAnalysisResult analyze(String logText, AppConfig config,
                                     boolean includeErrors, boolean includeOrderCart) {
        List<LogEntry> entries = new LogParser().parse(logText == null ? "" : logText);

        List<ErrorGroup> groups = Collections.emptyList();
        int errorOccurrences = 0;
        if (includeErrors) {
            ErrorFilter filter = new ErrorFilter();
            java.util.List<com.komus.loganalyzer.model.LogIncident> incidents = filter.findIncidents(entries);
            errorOccurrences = incidents.size();
            groups = filter.groupIncidents(incidents);
        }

        List<OrderCartLogEntry> orderCartLogs = includeOrderCart
                ? new OrderCartFilter().findOrderCartLogs(entries)
                : Collections.<OrderCartLogEntry>emptyList();

        String report = new ErrorReportWriter().buildReport(
                config.getStandCode(), config.getHacUrl(), config.getLogDate(),
                config.getTailLines(), orderCartLogs, groups);

        return new LogAnalysisResult(
                config.getStandCode(), config.getHacUrl(), config.getLogDate(),
                config.getTailLines(), entries.size(), errorOccurrences,
                groups, orderCartLogs, report, logText == null ? "" : logText,
                System.currentTimeMillis());
    }
}

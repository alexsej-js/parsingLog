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
        HacLogClient client = new HacLogClient(config);
        String logText = client.fetchConsoleLog();
        LogAnalysisResult result = analyze(logText, config, includeErrors, includeOrderCart);
        // PIM is best-effort: its failure must not break the main result.
        try {
            String pimText = client.fetchPimLog();
            return result.withPim(pimText, "");
        } catch (Exception pimFailure) {
            String message = pimFailure.getMessage();
            if (message == null || message.trim().isEmpty()) {
                message = pimFailure.getClass().getSimpleName();
            }
            return result.withPim("", message.length() > 300 ? message.substring(0, 300) : message);
        }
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

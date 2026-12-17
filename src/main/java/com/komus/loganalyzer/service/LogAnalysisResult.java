package com.komus.loganalyzer.service;

import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.OrderCartLogEntry;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Immutable outcome of one log analysis run (screen data + report text). */
public final class LogAnalysisResult {

    private final String standCode;
    private final String hacUrl;
    private final String logDate;
    private final int tailLines;
    private final int totalLines;
    private final int errorOccurrences;
    private final List<ErrorGroup> errorGroups;
    private final List<OrderCartLogEntry> orderCartLogs;
    private final String reportText;
    private final String rawLogText;
    private final String pimLogText;
    private final String pimError;
    private final long runAtMillis;

    public LogAnalysisResult(String standCode, String hacUrl, String logDate, int tailLines,
                             int totalLines, int errorOccurrences,
                             List<ErrorGroup> errorGroups,
                             List<OrderCartLogEntry> orderCartLogs,
                             String reportText, long runAtMillis) {
        this(standCode, hacUrl, logDate, tailLines, totalLines, errorOccurrences,
                errorGroups, orderCartLogs, reportText, "", runAtMillis);
    }

    public LogAnalysisResult(String standCode, String hacUrl, String logDate, int tailLines,
                             int totalLines, int errorOccurrences,
                             List<ErrorGroup> errorGroups,
                             List<OrderCartLogEntry> orderCartLogs,
                             String reportText, String rawLogText, long runAtMillis) {
        this.standCode = standCode;
        this.hacUrl = hacUrl;
        this.logDate = logDate;
        this.tailLines = tailLines;
        this.totalLines = totalLines;
        this.errorOccurrences = errorOccurrences;
        this.errorGroups = errorGroups == null
                ? Collections.<ErrorGroup>emptyList()
                : Collections.unmodifiableList(errorGroups);
        this.orderCartLogs = orderCartLogs == null
                ? Collections.<OrderCartLogEntry>emptyList()
                : Collections.unmodifiableList(orderCartLogs);
        this.reportText = reportText == null ? "" : reportText;
        this.rawLogText = rawLogText == null ? "" : rawLogText;
        this.pimLogText = "";
        this.pimError = "";
        this.runAtMillis = runAtMillis;
    }

    private LogAnalysisResult(LogAnalysisResult base, String pimLogText, String pimError) {
        this.standCode = base.standCode;
        this.hacUrl = base.hacUrl;
        this.logDate = base.logDate;
        this.tailLines = base.tailLines;
        this.totalLines = base.totalLines;
        this.errorOccurrences = base.errorOccurrences;
        this.errorGroups = base.errorGroups;
        this.orderCartLogs = base.orderCartLogs;
        this.reportText = base.reportText;
        this.rawLogText = base.rawLogText;
        this.pimLogText = pimLogText == null ? "" : pimLogText;
        this.pimError = pimError == null ? "" : pimError;
        this.runAtMillis = base.runAtMillis;
    }

    /** Copy carrying the PIM fetch outcome (text or human error text). */
    public LogAnalysisResult withPim(String pimText, String pimErrorText) {
        return new LogAnalysisResult(this, pimText, pimErrorText);
    }

    public String getStandCode() { return standCode; }
    public String getHacUrl() { return hacUrl; }
    public String getLogDate() { return logDate; }
    public int getTailLines() { return tailLines; }
    public int getTotalLines() { return totalLines; }
    public int getErrorOccurrences() { return errorOccurrences; }
    public List<ErrorGroup> getErrorGroups() { return errorGroups; }
    public List<OrderCartLogEntry> getOrderCartLogs() { return orderCartLogs; }
    public String getReportText() { return reportText; }
    /** Raw log exactly as received from the stand, before parsing/filtering. */
    public String getRawLogText() { return rawLogText; }
    public boolean hasRawLog() { return !rawLogText.isEmpty(); }
    /** Raw PIM log text, shown separately; never parsed for errors/orders. */
    public String getPimLogText() { return pimLogText; }
    /** PIM fetch failure text, empty when PIM was fetched (or not requested). */
    public String getPimError() { return pimError; }
    public boolean hasPimLog() { return !pimLogText.isEmpty(); }
    public long getRunAtMillis() { return runAtMillis; }

    public int getUniqueOrderCartIdCount() {
        Set<String> ids = new LinkedHashSet<String>();
        for (OrderCartLogEntry e : orderCartLogs) {
            ids.addAll(e.getIds());
        }
        return ids.size();
    }
}

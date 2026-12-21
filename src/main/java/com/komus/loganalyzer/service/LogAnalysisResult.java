package com.komus.loganalyzer.service;

import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.OrderCartLogEntry;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Immutable outcome of one log analysis run (screen data + report text). */
public final class LogAnalysisResult {

    /** Per-node fetch outcome for multi-node stands (Stage); empty for single-node. */
    public static final class NodeInfo {
        private final int index;
        private final String label;
        private final boolean ok;
        private final int lines;
        private final String error;

        public NodeInfo(int index, String label, boolean ok, int lines, String error) {
            this.index = index;
            this.label = label == null ? "" : label;
            this.ok = ok;
            this.lines = lines;
            this.error = error == null ? "" : error;
        }

        /** 1-based node number. */
        public int getIndex() { return index; }
        /** Human label, e.g. "нода 2 · https://u5w-s-hybris2.komus.net:9002". */
        public String getLabel() { return label; }
        public boolean isOk() { return ok; }
        /** Parsed log lines contributed by this node (0 when failed). */
        public int getLines() { return lines; }
        /** Human fetch error for failed nodes, "" when ok. */
        public String getError() { return error; }
    }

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
    private final List<NodeInfo> nodeResults;
    private final String pimNodeLabel;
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
        this.nodeResults = Collections.emptyList();
        this.pimNodeLabel = "";
        this.runAtMillis = runAtMillis;
    }

    private LogAnalysisResult(LogAnalysisResult base, String pimLogText, String pimError,
                              List<NodeInfo> nodeResults, String pimNodeLabel) {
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
        this.nodeResults = nodeResults == null
                ? Collections.<NodeInfo>emptyList()
                : Collections.unmodifiableList(new java.util.ArrayList<NodeInfo>(nodeResults));
        this.pimNodeLabel = pimNodeLabel == null ? "" : pimNodeLabel;
        this.runAtMillis = base.runAtMillis;
    }

    /** Copy carrying the PIM fetch outcome (text or human error text). */
    public LogAnalysisResult withPim(String pimText, String pimErrorText) {
        return new LogAnalysisResult(this, pimText, pimErrorText, nodeResults, pimNodeLabel);
    }

    /** Copy carrying per-node outcomes of a multi-node fetch. */
    public LogAnalysisResult withNodes(List<NodeInfo> nodes) {
        return new LogAnalysisResult(this, pimLogText, pimError, nodes, pimNodeLabel);
    }

    /** Copy marking which node the PIM log was taken from (multi-node stands). */
    public LogAnalysisResult withPimNode(String nodeLabel) {
        return new LogAnalysisResult(this, pimLogText, pimError, nodeResults, nodeLabel);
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
    /** Per-node fetch outcomes; empty for single-node stands. */
    public List<NodeInfo> getNodeResults() { return nodeResults; }
    /** Label of the node PIM was fetched from on multi-node stands, "" otherwise. */
    public String getPimNodeLabel() { return pimNodeLabel; }
    public boolean isMultiNode() { return nodeResults.size() > 1; }
    public long getRunAtMillis() { return runAtMillis; }

    public int getUniqueOrderCartIdCount() {
        Set<String> ids = new LinkedHashSet<String>();
        for (OrderCartLogEntry e : orderCartLogs) {
            ids.addAll(e.getIds());
        }
        return ids.size();
    }
}

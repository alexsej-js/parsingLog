package com.komus.loganalyzer.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One multi-line incident: a header entry plus its attached continuation lines
 * (exception lines, {@code Caused by} chain, stack frames).
 */
public final class LogIncident {

    private final LogEntry head;
    private final List<String> contextLines;
    private final String rootCause;
    private final int stackTraceLineCount;

    public LogIncident(LogEntry head, List<String> contextLines, String rootCause, int stackTraceLineCount) {
        this.head = head;
        this.contextLines = contextLines == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(contextLines));
        this.rootCause = rootCause == null ? "" : rootCause;
        this.stackTraceLineCount = stackTraceLineCount;
    }

    public LogEntry getHead() { return head; }
    public List<String> getContextLines() { return contextLines; }
    /** Last {@code Caused by} line of the incident, or empty if none was attached. */
    public String getRootCause() { return rootCause; }
    public int getStackTraceLineCount() { return stackTraceLineCount; }
}

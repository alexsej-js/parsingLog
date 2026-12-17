package com.komus.loganalyzer.model;

/**
 * Aggregated error group after deduplication.
 */
public final class ErrorGroup {

    private final LogEntry representative;
    private final int count;
    private final String rootCause;
    private final java.util.List<String> contextLines;

    public ErrorGroup(LogEntry representative, int count) {
        this(representative, count, "", null);
    }

    public ErrorGroup(LogEntry representative, int count, String rootCause,
                      java.util.List<String> contextLines) {
        this.representative = representative;
        this.count = count;
        this.rootCause = rootCause == null ? "" : rootCause;
        this.contextLines = contextLines == null
                ? java.util.Collections.<String>emptyList()
                : java.util.Collections.unmodifiableList(new java.util.ArrayList<String>(contextLines));
    }

    public LogEntry getRepresentative() {
        return representative;
    }

    public int getCount() {
        return count;
    }

    /** Root cause (last Caused by) of the representative incident, if any. */
    public String getRootCause() {
        return rootCause;
    }

    /** Attached context lines of the representative incident (exceptions, stack frames). */
    public java.util.List<String> getContextLines() {
        return contextLines;
    }
}

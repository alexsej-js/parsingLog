package com.komus.loganalyzer.model;

/**
 * Aggregated error group after deduplication.
 */
public final class ErrorGroup {

    private final LogEntry representative;
    private final int count;

    public ErrorGroup(LogEntry representative, int count) {
        this.representative = representative;
        this.count = count;
    }

    public LogEntry getRepresentative() {
        return representative;
    }

    public int getCount() {
        return count;
    }
}

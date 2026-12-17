package com.komus.loganalyzer.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Log line matched as order/cart related, with extracted business IDs if any.
 */
public final class OrderCartLogEntry {

    private final LogEntry entry;
    private final OrderCartKind kind;
    private final List<String> ids;
    private final List<com.komus.loganalyzer.reference.ErrorCodeMatch> codeMatches;

    public OrderCartLogEntry(LogEntry entry, OrderCartKind kind, List<String> ids) {
        this(entry, kind, ids, null);
    }

    public OrderCartLogEntry(LogEntry entry, OrderCartKind kind, List<String> ids,
                             List<com.komus.loganalyzer.reference.ErrorCodeMatch> codeMatches) {
        this.entry = entry;
        this.kind = kind == null ? OrderCartKind.UNSPECIFIED : kind;
        this.ids = ids == null || ids.isEmpty()
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(ids));
        this.codeMatches = codeMatches == null || codeMatches.isEmpty()
                ? Collections.<com.komus.loganalyzer.reference.ErrorCodeMatch>emptyList()
                : Collections.unmodifiableList(
                        new ArrayList<com.komus.loganalyzer.reference.ErrorCodeMatch>(codeMatches));
    }

    public LogEntry getEntry() {
        return entry;
    }

    public OrderCartKind getKind() {
        return kind;
    }

    public List<String> getIds() {
        return ids;
    }

    /** Handbook order error codes recognized in this line (only for order/cart lines). */
    public List<com.komus.loganalyzer.reference.ErrorCodeMatch> getCodeMatches() {
        return codeMatches;
    }

    /** Primary ID for grouping (first extracted). */
    public String getPrimaryId() {
        return ids.isEmpty() ? null : ids.get(0);
    }
}

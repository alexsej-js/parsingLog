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

    public OrderCartLogEntry(LogEntry entry, OrderCartKind kind, List<String> ids) {
        this.entry = entry;
        this.kind = kind == null ? OrderCartKind.UNSPECIFIED : kind;
        this.ids = ids == null || ids.isEmpty()
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(ids));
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

    /** Primary ID for grouping (first extracted). */
    public String getPrimaryId() {
        return ids.isEmpty() ? null : ids.get(0);
    }
}

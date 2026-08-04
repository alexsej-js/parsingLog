package com.komus.loganalyzer.model;

import java.util.Objects;

/**
 * Parsed log line (or a raw unmatched line treated as an error candidate).
 */
public final class LogEntry {

    private final int index;
    private final String level;
    private final String logger;
    private final String timestamp;
    private final String message;
    private final boolean parsed;

    public LogEntry(int index, String level, String logger, String timestamp, String message, boolean parsed) {
        this.index = index;
        this.level = level == null ? "" : level;
        this.logger = logger == null ? "" : logger;
        this.timestamp = timestamp == null ? "" : timestamp;
        this.message = message == null ? "" : message;
        this.parsed = parsed;
    }

    public static LogEntry parsed(int index, String level, String logger, String timestamp, String message) {
        return new LogEntry(index, level, logger, timestamp, message, true);
    }

    public static LogEntry raw(int index, String line) {
        return new LogEntry(index, "RAW", "", "", line, false);
    }

    public int getIndex() {
        return index;
    }

    public String getLevel() {
        return level;
    }

    public String getLogger() {
        return logger;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public String getMessage() {
        return message;
    }

    public boolean isParsed() {
        return parsed;
    }

    /** Normalized key for deduplication (level + message without volatile ids). */
    public String dedupKey() {
        return level.toUpperCase() + "|" + normalizeMessage(message);
    }

    static String normalizeMessage(String message) {
        String normalized = message.trim();
        // Collapse long hex/uuid-like tokens and pure numbers that often differ per occurrence
        normalized = normalized.replaceAll(
                "\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b",
                "<uuid>");
        normalized = normalized.replaceAll("\\b[0-9a-fA-F]{16,}\\b", "<hex>");
        normalized = normalized.replaceAll("\\b\\d{4,}\\b", "<num>");
        return normalized;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof LogEntry)) {
            return false;
        }
        LogEntry logEntry = (LogEntry) o;
        return index == logEntry.index
                && parsed == logEntry.parsed
                && Objects.equals(level, logEntry.level)
                && Objects.equals(logger, logEntry.logger)
                && Objects.equals(timestamp, logEntry.timestamp)
                && Objects.equals(message, logEntry.message);
    }

    @Override
    public int hashCode() {
        return Objects.hash(index, level, logger, timestamp, message, parsed);
    }

    @Override
    public String toString() {
        if (parsed && !timestamp.isEmpty()) {
            return String.format("[%d] %s | %s | %s | %s", index, timestamp, level, logger, message);
        }
        return String.format("[%d] %s", index, message);
    }
}

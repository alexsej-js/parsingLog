package com.komus.loganalyzer.filter;

import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.LogEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Selects error-like entries, drops pure stack-trace lines, deduplicates and sorts newest-first.
 */
public final class ErrorFilter {

    // Word-boundary aware: "DefaultDeviceDetectionFacade" must not match "fault",
    // "errorCode=0" must not match "error"; exception class names (IndexerException) still match.
    private static final Pattern ERROR_KEYWORD = Pattern.compile(
            "caused by:|\\b\\w+exception\\b|\\berror\\b|\\bfatal\\b|stack trace|unmarshal|\\bfault\\b|"
                    + "invalid content|error occurred|\\bfailed to\\b|\\bcannot\\b|\\bunable to\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern STACK_TRACE_LINE = Pattern.compile(
            "^\\s*at\\s+|\\bat\\s+(com\\.|org\\.|java\\.|sun\\.|jdk\\.|de\\.|net\\.|ru\\.)|\\u2026|\\.\\.\\.\\s*\\d+\\s+more",
            Pattern.CASE_INSENSITIVE
    );

    /**
     * Returns error candidates (not yet grouped), newest line index first.
     */
    public List<LogEntry> findErrors(List<LogEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return Collections.emptyList();
        }

        List<LogEntry> errors = new ArrayList<LogEntry>();
        for (LogEntry entry : entries) {
            if (isNoise(entry)) {
                continue;
            }
            // Stack-trace drop applies to raw continuation lines only: a parsed ERROR
            // header mentioning "at com.…" is a real error, not a stack frame.
            if (!entry.isParsed() && isStackTrace(entry.getMessage())) {
                continue;
            }
            if (isError(entry)) {
                errors.add(entry);
            }
        }

        errors.sort(new Comparator<LogEntry>() {
            @Override
            public int compare(LogEntry a, LogEntry b) {
                return Integer.compare(b.getIndex(), a.getIndex());
            }
        });
        return errors;
    }

    /**
     * Groups equal (normalized) messages. Representative is the newest occurrence.
     */
    public List<ErrorGroup> deduplicate(List<LogEntry> errorsNewestFirst) {
        if (errorsNewestFirst == null || errorsNewestFirst.isEmpty()) {
            return Collections.emptyList();
        }

        Map<String, MutableGroup> groups = new LinkedHashMap<String, MutableGroup>();
        for (LogEntry entry : errorsNewestFirst) {
            String key = entry.dedupKey();
            MutableGroup group = groups.get(key);
            if (group == null) {
                groups.put(key, new MutableGroup(entry));
            } else {
                group.count++;
            }
        }

        List<ErrorGroup> result = new ArrayList<ErrorGroup>(groups.size());
        for (MutableGroup g : groups.values()) {
            result.add(new ErrorGroup(g.representative, g.count));
        }
        return result;
    }

    boolean isError(LogEntry entry) {
        String level = entry.getLevel() == null ? "" : entry.getLevel().toUpperCase(Locale.ROOT);
        if ("ERROR".equals(level) || "FATAL".equals(level)) {
            return true;
        }
        if ("RAW".equals(level)) {
            return ERROR_KEYWORD.matcher(entry.getMessage()).find();
        }
        // WARN/INFO/DEBUG with explicit error keywords
        return ERROR_KEYWORD.matcher(entry.getMessage()).find();
    }

    boolean isStackTrace(String message) {
        return message != null && STACK_TRACE_LINE.matcher(message).find();
    }

    /**
     * Known-benign lines that are never incidents: JVM GC pauses, device-detection
     * DEBUG chatter and idle cron polls. Deliberately NOT here (user decision):
     * WARN about {@code encodedPassword} and ERROR cron "cannot be performed yet" —
     * those stay events.
     */
    boolean isNoise(LogEntry entry) {
        if (entry == null) {
            return false;
        }
        String message = entry.getMessage() == null ? "" : entry.getMessage();
        if (message.contains("[gc") && message.contains("GC(")) {
            return true;
        }
        if ("DefaultDeviceDetectionFacade".equals(entry.getLogger())
                || message.contains("Detected device")) {
            return true;
        }
        return message.contains("No requests found");
    }

    private static final class MutableGroup {
        private final LogEntry representative;
        private int count = 1;

        private MutableGroup(LogEntry representative) {
            this.representative = representative;
        }
    }
}

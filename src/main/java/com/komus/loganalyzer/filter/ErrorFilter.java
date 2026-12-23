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

    private static final java.util.regex.Pattern EXCEPTION_LINE = java.util.regex.Pattern.compile(
            "^[a-zA-Z_$][\\w.$]*(Exception|Error|Throwable)(:|\\s|$)");

    private static final java.util.regex.Pattern IPV4 = java.util.regex.Pattern.compile(
            "\\b\\d{1,3}(\\.\\d{1,3}){3}\\b");

    /**
     * Assembles multi-line incidents: an error header plus following continuation lines
     * (exception lines, {@code Caused by} chain, stack frames) form one incident.
     * Continuations with no preceding header (truncated log head) are dropped.
     * A second error header with the same timestamp as the current incident is treated
     * as part of that incident (Hybris logs all lines of one incident with one timestamp).
     * Result is sorted newest-first by header index.
     */
    public java.util.List<com.komus.loganalyzer.model.LogIncident> findIncidents(
            java.util.List<LogEntry> entries) {
        java.util.List<com.komus.loganalyzer.model.LogIncident> incidents =
                new java.util.ArrayList<com.komus.loganalyzer.model.LogIncident>();
        if (entries == null || entries.isEmpty()) {
            return incidents;
        }
        java.util.List<IncidentBuilder> builders = new java.util.ArrayList<IncidentBuilder>();
        IncidentBuilder current = null;
        for (LogEntry entry : entries) {
            if (isNoise(entry)) {
                if (entry.isParsed()) {
                    current = null;
                }
                continue;
            }
            if (isContinuation(entry, current)) {
                if (current != null) {
                    current.attach(entry, isStackTrace(entry.getMessage()));
                }
                continue;
            }
            if (isError(entry)) {
                if (current != null && sameTimestamp(current.head, entry)) {
                    current.attachHeader(entry);
                } else {
                    current = new IncidentBuilder(entry);
                    builders.add(current);
                }
                continue;
            }
            current = null;
        }
        for (IncidentBuilder builder : builders) {
            incidents.add(builder.build());
        }
        incidents.sort(new Comparator<com.komus.loganalyzer.model.LogIncident>() {
            @Override
            public int compare(com.komus.loganalyzer.model.LogIncident a,
                               com.komus.loganalyzer.model.LogIncident b) {
                return Integer.compare(b.getHead().getIndex(), a.getHead().getIndex());
            }
        });
        return incidents;
    }

    private boolean isContinuation(LogEntry entry, IncidentBuilder current) {
        if (entry.isParsed()) {
            return false;
        }
        String message = entry.getMessage() == null ? "" : entry.getMessage().trim();
        if (isStackTrace(message) || message.startsWith("Caused by:")
                || EXCEPTION_LINE.matcher(message).find()) {
            return true;
        }
        return current != null && sameTimestamp(current.head, entry);
    }

    private static boolean sameTimestamp(LogEntry a, LogEntry b) {
        return a != null && b != null
                && !a.getTimestamp().isEmpty()
                && a.getTimestamp().equals(b.getTimestamp());
    }

    /**
     * Groups incidents by root cause when present (last {@code Caused by}: exception class
     * + normalized message, IPs masked, message codes preserved), otherwise by the header's
     * level+logger+normalized message. Representative is the newest incident of the group.
     */
    public java.util.List<ErrorGroup> groupIncidents(
            java.util.List<com.komus.loganalyzer.model.LogIncident> incidentsNewestFirst) {
        java.util.List<ErrorGroup> result = new ArrayList<ErrorGroup>();
        if (incidentsNewestFirst == null || incidentsNewestFirst.isEmpty()) {
            return result;
        }
        Map<String, MutableGroup> groups = new LinkedHashMap<String, MutableGroup>();
        Map<String, com.komus.loganalyzer.model.LogIncident> representatives =
                new LinkedHashMap<String, com.komus.loganalyzer.model.LogIncident>();
        for (com.komus.loganalyzer.model.LogIncident incident : incidentsNewestFirst) {
            String key = incidentKey(incident);
            MutableGroup group = groups.get(key);
            if (group == null) {
                groups.put(key, new MutableGroup(incident.getHead()));
                representatives.put(key, incident);
            } else {
                group.count++;
            }
        }
        for (Map.Entry<String, MutableGroup> e : groups.entrySet()) {
            com.komus.loganalyzer.model.LogIncident rep = representatives.get(e.getKey());
            int count = e.getValue().count;
            java.util.List<com.komus.loganalyzer.reference.ErrorCodeMatch> codeMatches =
                    com.komus.loganalyzer.reference.OrderErrorCodes.defaults().findIn(incidentText(rep));
            java.util.List<Integer> codes = new java.util.ArrayList<Integer>();
            for (com.komus.loganalyzer.reference.ErrorCodeMatch match : codeMatches) {
                codes.add(match.getCode());
            }
            result.add(new ErrorGroup(rep.getHead(), count,
                    rep.getRootCause(), rep.getContextLines(),
                    CriticalityClassifier.classify(rep.getHead(), rep.getRootCause(), count, codes),
                    IncidentExplainer.explain(rep), codeMatches,
                    IncidentExplainer.explainFull(rep)));
        }
        // Critical first; the sort is stable, so newest-first order holds inside a level.
        result.sort(new Comparator<ErrorGroup>() {
            @Override
            public int compare(ErrorGroup a, ErrorGroup b) {
                return Integer.compare(a.getCriticality().ordinal(), b.getCriticality().ordinal());
            }
        });
        return result;
    }

    private static String incidentText(com.komus.loganalyzer.model.LogIncident incident) {
        StringBuilder sb = new StringBuilder(incident.getHead().getMessage());
        for (String line : incident.getContextLines()) {
            sb.append(' ').append(line);
        }
        if (!incident.getRootCause().isEmpty()) {
            sb.append(' ').append(incident.getRootCause());
        }
        return sb.toString();
    }

    static String incidentKey(com.komus.loganalyzer.model.LogIncident incident) {
        String rootCause = incident.getRootCause();
        if (rootCause != null && !rootCause.trim().isEmpty()) {
            String rc = rootCause.trim();
            if (rc.startsWith("Caused by:")) {
                rc = rc.substring("Caused by:".length()).trim();
            }
            rc = IPV4.matcher(rc).replaceAll("<ip>");
            int colon = rc.indexOf(':');
            String exceptionClass = colon >= 0 ? rc.substring(0, colon).trim() : rc;
            String detail = colon >= 0 ? rc.substring(colon + 1).trim() : "";
            String normalized = new LogEntry(0, "X", "", "", detail, true).dedupKey();
            return "RC|" + exceptionClass + "|" + normalized;
        }
        LogEntry head = incident.getHead();
        return "H|" + head.dedupKey() + "|" + head.getLogger();
    }

    private static final class IncidentBuilder {
        private final LogEntry head;
        private final java.util.List<String> contextLines = new java.util.ArrayList<String>();
        private String rootCause = "";
        private int stackTraceLineCount;

        IncidentBuilder(LogEntry head) {
            this.head = head;
        }

        void attach(LogEntry entry, boolean stackTrace) {
            contextLines.add(entry.getMessage());
            String message = entry.getMessage() == null ? "" : entry.getMessage().trim();
            if (message.startsWith("Caused by:")) {
                rootCause = message;
            }
            if (stackTrace) {
                stackTraceLineCount++;
            }
        }

        void attachHeader(LogEntry entry) {
            contextLines.add(entry.getLevel() + " [" + entry.getLogger() + "] " + entry.getMessage());
        }

        com.komus.loganalyzer.model.LogIncident build() {
            return new com.komus.loganalyzer.model.LogIncident(
                    head, contextLines, rootCause, stackTraceLineCount);
        }
    }

    private static final class MutableGroup {
        private final LogEntry representative;
        private int count = 1;

        private MutableGroup(LogEntry representative) {
            this.representative = representative;
        }
    }
}

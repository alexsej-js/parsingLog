package com.komus.loganalyzer.parser;

import com.komus.loganalyzer.model.LogEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses Hybris/tomcat console log lines into {@link LogEntry} objects.
 * Supports the real Hybris wrapper format
 * {@code INFO | jvm 1 | main | yyyy/MM/dd HH:mm:ss.SSS | <real level [thread] [ip] [Logger] message>}
 * as well as the legacy {@code LEVEL | a | b | timestamp | message} format.
 */
public final class LogParser {

    private static final Pattern LOG_PATTERN = Pattern.compile(
            "^(INFO|WARN|ERROR|DEBUG|TRACE|FATAL)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\S+)\\s*\\|\\s*([\\d/:\\s.-]+)\\s*\\|\\s*(.*)$"
    );

    private static final Pattern BRACKET_PATTERN = Pattern.compile(
            "^(INFO|WARN|ERROR|DEBUG|TRACE|FATAL)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\[.*?\\]\\s*.*)$"
    );

    /** Hybris wrapper: outer level/jvm/main are constant, the real entry is after the last header field. */
    private static final Pattern WRAPPER_PATTERN = Pattern.compile(
            "^\\S+\\s*\\|\\s*jvm\\s+\\S+\\s*\\|\\s*\\S+\\s*\\|\\s*"
                    + "(\\d{4}/\\d{2}/\\d{2}\\s+\\d{2}:\\d{2}:\\d{2}\\.\\d+)\\s*\\|\\s*(.*)$"
    );

    private static final Pattern INNER_LEVEL = Pattern.compile(
            "^(INFO|WARN|ERROR|DEBUG|TRACE|FATAL)\\s+(.*)$"
    );

    private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");

    /** ANSI CSI escape sequences (e.g. ESC[1;31m / ESC[m) some stands wrap log levels in. */
    private static final Pattern ANSI_CSI = Pattern.compile("\u001B\\[[0-9;?]*[ -/]*[@-~]");

    /** Removes ANSI CSI sequences so coloured levels parse like plain ones. */
    static String stripAnsi(String text) {
        return text == null ? "" : ANSI_CSI.matcher(text).replaceAll("");
    }

    public List<LogEntry> parse(String logText) {
        if (logText == null || logText.isEmpty()) {
            return Collections.emptyList();
        }

        String[] lines = logText.split("\\R");
        List<LogEntry> entries = new ArrayList<LogEntry>(Math.min(lines.length, 10_000));

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line == null) {
                continue;
            }
            String trimmed = stripAnsi(line.trim());
            if (trimmed.isEmpty()) {
                continue;
            }

            Matcher wrapper = WRAPPER_PATTERN.matcher(trimmed);
            if (wrapper.matches()) {
                entries.add(parseWrapperLine(i, wrapper.group(1), wrapper.group(2).trim()));
                continue;
            }

            Matcher m = LOG_PATTERN.matcher(trimmed);
            if (!m.matches()) {
                m = BRACKET_PATTERN.matcher(trimmed);
            }

            if (m.matches()) {
                entries.add(LogEntry.parsed(
                        i,
                        m.group(1),
                        m.group(2),
                        m.group(4).trim(),
                        m.group(5).trim()));
            } else {
                entries.add(LogEntry.raw(i, trimmed));
            }
        }
        return entries;
    }

    /**
     * Parses the content after the wrapper header. Lines with a real inner level become
     * parsed entries (logger = first non-IP bracket group after the thread group);
     * lines without one (exceptions, stack frames, GC) keep the wrapper timestamp as RAW.
     */
    private LogEntry parseWrapperLine(int index, String timestamp, String content) {
        Matcher levelMatcher = INNER_LEVEL.matcher(content);
        if (!levelMatcher.matches()) {
            return new LogEntry(index, "RAW", "", timestamp, content, false);
        }
        String level = levelMatcher.group(1);
        String rest = levelMatcher.group(2).trim();

        List<String> groups = new ArrayList<String>();
        String parenToken = null;
        while (rest.startsWith("[")) {
            int close = rest.indexOf(']');
            if (close < 0) {
                break;
            }
            groups.add(rest.substring(1, close).trim());
            rest = rest.substring(close + 1).trim();
            if (rest.startsWith("(")) {
                int closeParen = rest.indexOf(')');
                if (closeParen >= 0 && parenToken == null) {
                    parenToken = rest.substring(0, closeParen + 1);
                    rest = rest.substring(closeParen + 1).trim();
                }
            }
        }

        String logger = "";
        List<String> contextGroups = new ArrayList<String>();
        for (int g = 1; g < groups.size(); g++) {
            String group = groups.get(g);
            if (IPV4.matcher(group).matches()) {
                continue;
            }
            if (logger.isEmpty()) {
                logger = group;
            } else {
                contextGroups.add(group);
            }
        }

        StringBuilder message = new StringBuilder();
        if (parenToken != null) {
            message.append(parenToken).append(' ');
        }
        for (String group : contextGroups) {
            message.append('[').append(group).append("] ");
        }
        message.append(rest);
        return LogEntry.parsed(index, level, logger, timestamp, message.toString().trim());
    }
}

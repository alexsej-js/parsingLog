package com.komus.loganalyzer.parser;

import com.komus.loganalyzer.model.LogEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses Hybris/tomcat console log lines into {@link LogEntry} objects.
 */
public final class LogParser {

    private static final Pattern LOG_PATTERN = Pattern.compile(
            "^(INFO|WARN|ERROR|DEBUG|TRACE|FATAL)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\S+)\\s*\\|\\s*([\\d/:\\s.-]+)\\s*\\|\\s*(.*)$"
    );

    private static final Pattern BRACKET_PATTERN = Pattern.compile(
            "^(INFO|WARN|ERROR|DEBUG|TRACE|FATAL)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\[.*?\\]\\s*.*)$"
    );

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
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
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
}

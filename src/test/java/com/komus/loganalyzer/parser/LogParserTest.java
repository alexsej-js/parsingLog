package com.komus.loganalyzer.parser;

import com.komus.loganalyzer.model.LogEntry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogParserTest {

    private final LogParser parser = new LogParser();

    @Test
    void parsesStandardHybrisLine() {
        String line = "ERROR | hybris | http-8080 | 2026-08-04 12:00:01.123 | Something failed";
        List<LogEntry> entries = parser.parse(line);

        assertEquals(1, entries.size());
        LogEntry e = entries.get(0);
        assertTrue(e.isParsed());
        assertEquals("ERROR", e.getLevel());
        assertEquals("hybris", e.getLogger());
        assertEquals("2026-08-04 12:00:01.123", e.getTimestamp());
        assertEquals("Something failed", e.getMessage());
    }

    @Test
    void parsesBracketMessageLine() {
        String line = "WARN | acc | t1 | ts | [Order] invalid content received";
        List<LogEntry> entries = parser.parse(line);

        assertEquals(1, entries.size());
        assertTrue(entries.get(0).isParsed());
        assertEquals("WARN", entries.get(0).getLevel());
        assertTrue(entries.get(0).getMessage().contains("invalid content"));
    }

    @Test
    void keepsUnmatchedAsRaw() {
        List<LogEntry> entries = parser.parse("not a log line at all");
        assertEquals(1, entries.size());
        assertFalse(entries.get(0).isParsed());
        assertEquals("RAW", entries.get(0).getLevel());
    }

    @Test
    void skipsBlankLines() {
        List<LogEntry> entries = parser.parse("\n\nINFO | a | b | 12:00 | ok\n\n");
        assertEquals(1, entries.size());
    }
}

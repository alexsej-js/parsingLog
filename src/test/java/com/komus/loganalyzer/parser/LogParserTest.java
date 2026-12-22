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
    void parsesWrapperErrorLineWithRealLevelAndLogger() {
        String line = "INFO   | jvm 1    | main    | 2026/12/17 08:30:11.929 | ERROR [solr indexer thread] "
                + "[DefaultIndexerWorker] failed to process index items";
        List<LogEntry> entries = parser.parse(line);
        assertEquals(1, entries.size());
        LogEntry e = entries.get(0);
        assertTrue(e.isParsed());
        assertEquals("ERROR", e.getLevel());
        assertEquals("DefaultIndexerWorker", e.getLogger());
        assertEquals("2026/12/17 08:30:11.929", e.getTimestamp());
        assertEquals("failed to process index items", e.getMessage());
    }

    @Test
    void parsesWrapperLineWithIpAndThread() {
        String line = "INFO   | jvm 1    | main    | 2026/12/17 08:41:11.432 | WARN  [hybrisHTTP95] "
                + "[10.0.0.2] [ExtensibleItemEJB] Error decrypting property";
        LogEntry e = parser.parse(line).get(0);
        assertEquals("WARN", e.getLevel());
        assertEquals("ExtensibleItemEJB", e.getLogger());
    }

    @Test
    void ansiColoredErrorParsesLikePlain() {
        String esc = "\u001B";
        String line = "INFO   | jvm 1    | main    | 2026/12/21 22:41:36.654 | " + esc + "[1;31mERROR "
                + "[hybrisHTTP64] [10.224.32.205] [DefaultWidgetInstanceManager] Error during send output";
        LogEntry e = parser.parse(line).get(0);
        assertTrue(e.isParsed());
        assertEquals("ERROR", e.getLevel());
        assertEquals("DefaultWidgetInstanceManager", e.getLogger());
        assertEquals("Error during send output", e.getMessage());
        assertFalse(e.getMessage().contains(esc));
        assertFalse(e.getMessage().contains("[1;31m"));
    }

    @Test
    void ansiResetErrorParsesLikePlain() {
        String esc = "\u001B";
        String line = "INFO   | jvm 1    | main    | 2026/12/21 22:42:01.100 | " + esc + "[mERROR "
                + "[hybrisHTTP45] [10.224.32.205] [DefaultKomusOrderApprovalService] "
                + "Unable to receive the order because the approval process was not found";
        LogEntry e = parser.parse(line).get(0);
        assertTrue(e.isParsed());
        assertEquals("ERROR", e.getLevel());
        assertEquals("DefaultKomusOrderApprovalService", e.getLogger());
        assertTrue(e.getMessage().startsWith("Unable to receive the order"));
        assertFalse(e.getMessage().contains(esc));
    }

    @Test
    void ansiColoredErrorsGetHighCriticality() {
        String esc = "\u001B";
        String line = "INFO   | jvm 1    | main    | 2026/12/21 22:41:36.654 | " + esc + "[1;31mERROR "
                + "[hybrisHTTP64] [10.224.32.205] [DefaultWidgetInstanceManager] Error during send output";
        com.komus.loganalyzer.filter.ErrorFilter filter =
                new com.komus.loganalyzer.filter.ErrorFilter();
        java.util.List<com.komus.loganalyzer.model.ErrorGroup> groups =
                filter.groupIncidents(filter.findIncidents(parser.parse(line)));
        assertEquals(1, groups.size());
        assertEquals(com.komus.loganalyzer.model.Criticality.HIGH, groups.get(0).getCriticality());
    }

    @Test
    void wrapperContinuationKeepsWrapperTimestamp() {
        String line = "INFO   | jvm 1    | main    | 2026/12/17 08:30:11.929 | "
                + "de.hybris.platform.solrfacetsearch.indexer.exceptions.IndexerException: boom";
        LogEntry e = parser.parse(line).get(0);
        assertFalse(e.isParsed());
        assertEquals("RAW", e.getLevel());
        assertEquals("2026/12/17 08:30:11.929", e.getTimestamp());
        assertTrue(e.getMessage().startsWith("de.hybris.platform"));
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

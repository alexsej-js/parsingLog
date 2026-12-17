package com.komus.loganalyzer.filter;

import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.LogEntry;
import com.komus.loganalyzer.model.LogIncident;
import com.komus.loganalyzer.parser.LogParser;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ErrorIncidentTest {

    private List<LogEntry> fixtureEntries() throws Exception {
        InputStream in = getClass().getResourceAsStream("/sample-log-excerpt.txt");
        assertTrue(in != null, "fixture /sample-log-excerpt.txt must exist");
        byte[] bytes = new byte[in.available()];
        int read = in.read(bytes);
        in.close();
        String text = new String(bytes, 0, read, StandardCharsets.UTF_8);
        return new LogParser().parse(text);
    }

    @Test
    void fixtureParsesWrapperAndGoldenIncidents() throws Exception {
        List<LogEntry> entries = fixtureEntries();
        assertEquals(21, entries.size());

        ErrorFilter filter = new ErrorFilter();
        List<LogIncident> incidents = filter.findIncidents(entries);
        List<ErrorGroup> groups = filter.groupIncidents(incidents);

        // indexer, cron-cannot-perform, SolrIndexerJob warn, encodedPassword warn,
        // stockLevel, Editor, B2B workflow = 7 incidents/groups on the excerpt
        assertEquals(7, incidents.size());
        assertEquals(7, groups.size());

        // indexer incident is exactly one group, context attached (exception + 2 stack lines)
        int indexerGroups = 0;
        ErrorGroup indexer = null;
        for (ErrorGroup g : groups) {
            if ("DefaultIndexerWorker".equals(g.getRepresentative().getLogger())) {
                indexerGroups++;
                indexer = g;
            }
        }
        assertEquals(1, indexerGroups);
        assertEquals(3, indexer.getContextLines().size());

        // stockLevel: ERROR + ExecutionException + same-timestamp ERROR = one incident
        int stockIncidents = 0;
        for (LogIncident incident : incidents) {
            if ("KomusDefaultMQConsumerService".equals(incident.getHead().getLogger())) {
                stockIncidents++;
                assertEquals(2, incident.getContextLines().size());
            }
        }
        assertEquals(1, stockIncidents);

        // Noise never becomes an incident head; user-confirmed events do
        boolean encodedPasswordPresent = false;
        boolean cronCannotPerformPresent = false;
        for (LogIncident incident : incidents) {
            String head = incident.getHead().getMessage();
            assertFalse(head.contains("Detected device"));
            assertFalse(head.contains("GC("));
            assertFalse(head.contains("No requests found"));
            if (head.contains("encodedPassword")) {
                encodedPasswordPresent = true;
            }
            if (head.contains("cannot be performed yet")) {
                cronCannotPerformPresent = true;
            }
            // truncated orphan tail at the start produces no incident
            assertTrue(incident.getHead().getIndex() >= 8);
        }
        assertTrue(encodedPasswordPresent);
        assertTrue(cronCannotPerformPresent);
    }

    @Test
    void fixtureGroupsHaveHumanExplanationsAndCriticality() throws Exception {
        List<LogEntry> entries = fixtureEntries();
        ErrorFilter filter = new ErrorFilter();
        List<ErrorGroup> groups = filter.groupIncidents(filter.findIncidents(entries));

        ErrorGroup indexer = null;
        ErrorGroup stock = null;
        for (ErrorGroup g : groups) {
            if ("DefaultIndexerWorker".equals(g.getRepresentative().getLogger())) {
                indexer = g;
            }
            if ("KomusDefaultMQConsumerService".equals(g.getRepresentative().getLogger())) {
                stock = g;
            }
            // every group on the fixture gets a human explanation, none leaks a PK
            assertFalse(g.getExplanation().isEmpty(), g.getRepresentative().getMessage());
            assertFalse(g.getExplanation().contains("10000000000001"));
        }
        assertTrue(indexer.getExplanation().contains("Не найден текст сообщения по коду"));
        assertTrue(indexer.getExplanation().contains("text.history.order.status.display.PROGRESS"));
        assertEquals(com.komus.loganalyzer.model.Criticality.HIGH, indexer.getCriticality());
        assertTrue(stock.getExplanation().contains("очереди"));
    }

    @Test
    void rootCauseGroupingMergesRepeatsWithDifferentPks() {
        String log = String.join("\n",
                "INFO   | jvm 1    | main    | 2026/12/17 08:30:11.929 | ERROR [t] [Indexer] failed to index PK 10000000000001",
                "INFO   | jvm 1    | main    | 2026/12/17 08:30:11.929 | com.example.IndexerException: Failed PK 10000000000001",
                "INFO   | jvm 1    | main    | 2026/12/17 08:30:11.929 | Caused by: org.springframework.context.NoSuchMessageException: No message found under code 'text.history.order.status.display.PROGRESS' for locale 'ru'.",
                "INFO   | jvm 1    | main    | 2026/12/17 08:40:11.929 | ERROR [t] [Indexer] failed to index PK 10000000000999",
                "INFO   | jvm 1    | main    | 2026/12/17 08:40:11.929 | com.example.IndexerException: Failed PK 10000000000999",
                "INFO   | jvm 1    | main    | 2026/12/17 08:40:11.929 | Caused by: org.springframework.context.NoSuchMessageException: No message found under code 'text.history.order.status.display.PROGRESS' for locale 'ru'.");
        List<LogEntry> entries = new LogParser().parse(log);
        ErrorFilter filter = new ErrorFilter();
        List<LogIncident> incidents = filter.findIncidents(entries);
        assertEquals(2, incidents.size());
        assertTrue(incidents.get(0).getRootCause().contains("NoSuchMessageException"));

        List<ErrorGroup> groups = filter.groupIncidents(incidents);
        assertEquals(1, groups.size());
        assertEquals(2, groups.get(0).getCount());
        assertTrue(groups.get(0).getRootCause().contains("text.history.order.status.display.PROGRESS"));
        assertTrue(ErrorFilter.incidentKey(incidents.get(0)).contains("text.history.order.status.display.PROGRESS"));
        assertFalse(ErrorFilter.incidentKey(incidents.get(0)).contains("10000000000001"));
    }

    @Test
    void newHeaderBreaksIncidentAndOrphansAreDropped() {
        String log = String.join("\n",
                "Caused by: com.example.OrphanException: no head",
                "INFO   | jvm 1    | main    | 2026/12/17 08:30:11.929 | ERROR [t] [Svc] first failure",
                "INFO   | jvm 1    | main    | 2026/12/17 08:30:12.000 | INFO  [t] [Svc] all good",
                "INFO   | jvm 1    | main    | 2026/12/17 08:30:12.001 | com.example.LateException: should be orphan");
        List<LogIncident> incidents = new ErrorFilter().findIncidents(new LogParser().parse(log));
        assertEquals(1, incidents.size());
        assertEquals(0, incidents.get(0).getContextLines().size());
    }
}

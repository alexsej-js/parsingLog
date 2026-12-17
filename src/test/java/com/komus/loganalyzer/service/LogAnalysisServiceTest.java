package com.komus.loganalyzer.service;

import com.komus.loganalyzer.config.AppConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogAnalysisServiceTest {

    private static final String LOG = String.join("\n",
            "ERROR | hybris | http-8080 | 2026-08-04 12:00:01.123 | Something failed",
            "ERROR | hybris | http-8080 | 2026-08-04 12:00:02.123 | Something failed",
            "INFO | OrderFacade | http-8080 | 2026-08-04 12:00:03.123 | order 204961996 placed",
            "WARN | acc | t1 | ts | [Order] invalid content received",
            "just a raw line");

    private AppConfig config() {
        return AppConfig.builder()
                .standCode("TEST").hacUrl("http://127.0.0.1/hac/console/scripting/execute")
                .username("user").password("secret").tailLines(100).logDate("20260804")
                .build();
    }

    @Test
    void analyzesFixtureLogWithoutNetwork() {
        LogAnalysisResult r = new LogAnalysisService().analyze(LOG, config(), true, true);
        assertEquals(5, r.getTotalLines());
        assertEquals(3, r.getErrorOccurrences());
        assertEquals(2, r.getErrorGroups().size());
        // Criticality order: the HIGH error group now precedes the NORMAL warn group.
        assertEquals(2, r.getErrorGroups().get(0).getCount());
        assertFalse(r.getOrderCartLogs().isEmpty());
        assertEquals(1, r.getUniqueOrderCartIdCount());
        assertTrue(r.getReportText().contains("=== ОШИБКИ ==="));
        assertTrue(r.getReportText().contains("204961996"));
        assertFalse(r.getReportText().contains("secret"));
    }

    @Test
    void rawLogIsPreservedByteForByte() {
        LogAnalysisResult r = new LogAnalysisService().analyze(LOG, config(), true, true);
        assertEquals(LOG, r.getRawLogText());
        assertTrue(r.hasRawLog());
        LogAnalysisResult empty = new LogAnalysisService().analyze("", config(), true, true);
        assertFalse(empty.hasRawLog());
    }

    @Test
    void filtersCanBeDisabledIndependently() {
        LogAnalysisResult noErrors = new LogAnalysisService().analyze(LOG, config(), false, true);
        assertEquals(0, noErrors.getErrorOccurrences());
        assertTrue(noErrors.getErrorGroups().isEmpty());
        assertFalse(noErrors.getOrderCartLogs().isEmpty());

        LogAnalysisResult noOrders = new LogAnalysisService().analyze(LOG, config(), true, false);
        assertTrue(noOrders.getOrderCartLogs().isEmpty());
        assertFalse(noOrders.getErrorGroups().isEmpty());
    }

    @Test
    void emptyLogIsNotAnError() {
        LogAnalysisResult r = new LogAnalysisService().analyze("", config(), true, true);
        assertEquals(0, r.getTotalLines());
        assertTrue(r.getReportText().contains("(ошибок не найдено)"));
    }
}

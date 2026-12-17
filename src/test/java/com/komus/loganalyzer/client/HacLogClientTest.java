package com.komus.loganalyzer.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HacLogClientTest {

    @Test
    void pimScriptMatchesUserScriptWithFixedTail1000() {
        String script = HacLogClient.buildPimScript("20261217", java.time.LocalDate.of(2026, 12, 18));
        assertEquals("println \"tail -n 1000 ../../../../log/integration/pim/pim-20261217.log\""
                + ".execute().text", script);
        assertEquals(1000, HacLogClient.PIM_TAIL_LINES);
    }

    @Test
    void pimScriptForTodayUsesCurrentDayFileWithoutDate() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 17);
        String script = HacLogClient.buildPimScript("20261217", today);
        assertEquals("println \"tail -n 1000 ../../../../log/integration/pim/pim-current-day.log\""
                + ".execute().text", script);
        assertFalse(script.contains("20261217"));
    }

    @Test
    void pimScriptForPastAndFutureDatesUsesDatedFile() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 17);
        assertTrue(HacLogClient.buildPimScript("20261216", today).contains("pim-20261216.log"));
        assertTrue(HacLogClient.buildPimScript("20261218", today).contains("pim-20261218.log"));
    }

    @Test
    void pimScriptDefaultTodayReferenceIsLocalDateNow() {
        String today = java.time.LocalDate.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("uuuuMMdd"));
        assertTrue(HacLogClient.buildPimScript(today).contains("pim-current-day.log"));
        assertTrue(HacLogClient.buildPimScript("20000101").contains("pim-20000101.log"));
    }

    @Test
    void consoleScriptKeepsGivenTail() {
        assertTrue(HacLogClient.buildConsoleScript(500, "20261217")
                .contains("tail -n 500 ../../../../log/tomcat/console-20261217.log"));
    }

    @Test
    void invalidDatesAreRejectedBeforeScriptBuilding() {
        assertThrows(IllegalArgumentException.class, () -> HacLogClient.buildPimScript("20261301"));
        assertThrows(IllegalArgumentException.class, () -> HacLogClient.buildPimScript("20260230"));
        assertThrows(IllegalArgumentException.class, () -> HacLogClient.buildPimScript("20261217; rm -rf /"));
        assertThrows(IllegalArgumentException.class, () -> HacLogClient.buildPimScript("2026-12-17"));
        assertThrows(IllegalArgumentException.class, () -> HacLogClient.buildPimScript("../../etc"));
        assertThrows(IllegalArgumentException.class, () -> HacLogClient.buildPimScript(""));
        assertThrows(IllegalArgumentException.class, () -> HacLogClient.buildPimScript(null));
        assertThrows(IllegalArgumentException.class, () -> HacLogClient.buildConsoleScript(100, "2026/12/17"));
    }
}

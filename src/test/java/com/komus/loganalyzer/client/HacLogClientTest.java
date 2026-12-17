package com.komus.loganalyzer.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HacLogClientTest {

    @Test
    void pimScriptMatchesUserScriptWithFixedTail1000() {
        String script = HacLogClient.buildPimScript("20261217");
        assertEquals("println \"tail -n 1000 ../../../../log/integration/pim/pim-20261217.log\""
                + ".execute().text", script);
        assertEquals(1000, HacLogClient.PIM_TAIL_LINES);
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

package com.komus.loganalyzer.pim;

import com.komus.loganalyzer.model.Criticality;
import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.LogEntry;
import com.komus.loganalyzer.reference.ErrorCodeMatch;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PimErrorCorrelatorTest {

    private static ErrorGroup group(String rootCause, String message, List<ErrorCodeMatch> codes) {
        return new ErrorGroup(LogEntry.parsed(0, "ERROR", "svc", "2026-12-17 12:00:01", message),
                1, rootCause, Collections.<String>emptyList(), Criticality.HIGH, "", codes);
    }

    @Test
    void linksOnlyByExceptionNotByHandbookCodeOrTime() {
        List<PimMessage> pim = new PimLogParser().parse(String.join("\n",
                "2026-12-17 12:00:02 ERROR Pim Response status: 500",
                "Response body: {\"error\": \"код 500: Informix failure\"}",
                "2026-12-17 12:00:03 ERROR Pim java.lang.IllegalStateException: broken for order 777001",
                "2026-12-17 12:00:04 INFO Pim unrelated message at nearly the same time"));

        ErrorGroup byCode = group("Caused by: SQLException: informix",
                "Order failed with код 500", Arrays.asList(new ErrorCodeMatch(500,
                        Arrays.asList("код 500: Informix"))));
        ErrorGroup byException = group("Caused by: java.lang.IllegalStateException: broken",
                "failed for Order: 777001", Collections.<ErrorCodeMatch>emptyList());
        ErrorGroup unrelated = group("Caused by: NullPointerException: other",
                "totally different problem", Collections.<ErrorCodeMatch>emptyList());

        List<PimErrorCorrelator.Correlation> links = PimErrorCorrelator.correlate(
                Arrays.asList(byCode, byException, unrelated), pim);

        // PIM #1 shares handbook code 500 with byCode, but PIM does not handle
        // orders, so number/handbook coincidences must NOT link. Only the
        // shared IllegalStateException (PIM #2) links.
        assertEquals(1, links.size());
        assertEquals(2, links.get(0).getPimIndex());
        assertTrue(links.get(0).getReasons().toString().contains("IllegalStateException"));
        assertTrue(links.get(0).getReasons().toString().indexOf("справочник") < 0);
    }

    @Test
    void emptyGroupTitleFallsBackToTimestampAndLogger() {
        ErrorGroup untitled = new ErrorGroup(
                LogEntry.parsed(0, "ERROR", "CheckoutService", "2026-12-17 12:00:01", ""),
                1, "", Collections.<String>emptyList(), Criticality.NORMAL, "",
                Collections.<ErrorCodeMatch>emptyList());
        List<PimMessage> pim = new PimLogParser().parse(
                "2026-12-17 12:00:02 ERROR Pim java.lang.IllegalStateException: broken");
        ErrorGroup titled = group("Caused by: java.lang.IllegalStateException: broken",
                "boom", Collections.<ErrorCodeMatch>emptyList());

        List<PimErrorCorrelator.Correlation> links = PimErrorCorrelator.correlate(
                Arrays.asList(untitled, titled), pim);
        assertEquals(1, links.size());

        // Direct check of the fallback used when a group has no title at all:
        List<PimErrorCorrelator.Correlation> onlyUntitled = PimErrorCorrelator.correlate(
                Arrays.asList(new ErrorGroup(
                        LogEntry.parsed(0, "ERROR", "CheckoutService", "2026-12-17 12:00:01",
                                "java.lang.IllegalStateException: broken"),
                        1, "", Collections.<String>emptyList(), Criticality.NORMAL, "",
                        Collections.<ErrorCodeMatch>emptyList())), pim);
        assertEquals(1, onlyUntitled.size());
        assertTrue(onlyUntitled.get(0).getGroupSummary().contains("IllegalStateException"));
    }
}

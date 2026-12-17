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
    void linksByCodeExceptionAndOrderButNotByTimeAlone() {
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

        assertEquals(2, links.size());
        assertEquals(1, links.get(0).getPimIndex());
        assertTrue(links.get(0).getReasons().toString().contains("500"));
        assertEquals(2, links.get(1).getPimIndex());
        // PIM #3 shares only the time window with everything: no link.
        for (PimErrorCorrelator.Correlation c : links) {
            assertTrue(c.getPimIndex() != 3);
        }
    }
}

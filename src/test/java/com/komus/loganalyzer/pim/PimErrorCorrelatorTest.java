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

    @Test
    void realPimMainPairLinksBySharedErrorText() {
        // Anonymized live sample: the main log has CannotCreateReferencedItemException
        // at 12:55:56 local; PIM (ECS JSON) has no exception class, only the same
        // English error sentence in odataResponse.error.message.value and @timestamp
        // 09:55:56Z — the same instant in UTC.
        String pimLine = "{\"@timestamp\":\"2026-12-17T09:55:56.103Z\",\"log.level\": \"INFO\", \"message\":{\"request\":{\"classificationAttribute\":{\"code\":\"99110000\"}},\"headers\":{\"content-type\":\"application/json\"},\"httpStatusCode\":400,\"odataResponse\":{\"error\":{\"code\":\"missing_nav_property\",\"message\":{\"lang\":\"en\",\"value\":\"Item referenced by attribute [classificationAttribute] in [ClassAttributeAssignment] item does not exist in the system. Cannot create referenced item for this attribute because it is not partof or autocreate for the item that it belongs to.\"}}}}}";
        List<PimMessage> pim = new PimLogParser().parse(pimLine);
        ErrorGroup main = new ErrorGroup(
                LogEntry.parsed(0, "ERROR", "CustomODataExceptionAwareErrorCallback",
                        "2026/12/17 12:55:56.104",
                        "Handling exception class de.hybris.platform.inboundservices.persistence.CannotCreateReferencedItemException: Item referenced by attribute [classificationAttribute] in [ClassAttributeAssignment] item does not exist in the system. Cannot create referenced item for this attribute because it is not partof or autocreate for the item that it belongs to."),
                1, "Исключение CannotCreateReferencedItemException: Item referenced by attribute [classificationAttribute] in [ClassAttributeAssignment] item does not exist in the system.",
                Collections.<String>emptyList(), Criticality.HIGH, "",
                Collections.<ErrorCodeMatch>emptyList());

        List<PimErrorCorrelator.Correlation> links = PimErrorCorrelator.correlate(
                Arrays.asList(main), pim);
        assertEquals(1, links.size());
        assertTrue(links.get(0).getReasons().toString().contains("общий текст ошибки"),
                links.get(0).getReasons().toString());
        assertTrue(links.get(0).getReasons().toString().contains("время совпадает"),
                links.get(0).getReasons().toString());

        // Close time alone (same instant, different error text) must not link.
        List<PimMessage> other = new PimLogParser().parse(
                "{\"@timestamp\":\"2026-12-17T09:55:56.500Z\",\"message\":{\"httpStatusCode\":400,\"odataResponse\":{\"error\":{\"message\":{\"value\":\"Completely different validation problem happened here.\"}}}}}");
        assertTrue(PimErrorCorrelator.correlate(Arrays.asList(main), other).isEmpty());
    }
}

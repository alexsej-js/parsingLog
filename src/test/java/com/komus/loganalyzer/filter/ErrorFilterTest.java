package com.komus.loganalyzer.filter;

import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.LogEntry;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ErrorFilterTest {

    private final ErrorFilter filter = new ErrorFilter();

    @Test
    void treatsErrorLevelAsErrorWithoutKeywords() {
        LogEntry entry = LogEntry.parsed(1, "ERROR", "svc", "12:00", "operation returned null");
        assertTrue(filter.isError(entry));
    }

    @Test
    void treatsFatalAsError() {
        LogEntry entry = LogEntry.parsed(1, "FATAL", "svc", "12:00", "shutdown");
        assertTrue(filter.isError(entry));
    }

    @Test
    void detectsKeywordsInWarn() {
        LogEntry entry = LogEntry.parsed(1, "WARN", "svc", "12:00", "Caused by: NullPointerException");
        assertTrue(filter.isError(entry));
    }

    @Test
    void ignoresInfoWithoutKeywords() {
        LogEntry entry = LogEntry.parsed(1, "INFO", "svc", "12:00", "started successfully");
        assertFalse(filter.isError(entry));
    }

    @Test
    void dropsStackTraceLines() {
        List<LogEntry> entries = Arrays.asList(
                LogEntry.parsed(0, "ERROR", "svc", "12:00", "boom Exception"),
                LogEntry.raw(1, "    at com.example.Foo.bar(Foo.java:10)"),
                LogEntry.raw(2, "    at org.springframework.Something.run(Something.java:20)")
        );

        List<LogEntry> errors = filter.findErrors(entries);
        assertEquals(1, errors.size());
        assertEquals("boom Exception", errors.get(0).getMessage());
    }

    @Test
    void sortsNewestFirst() {
        List<LogEntry> entries = Arrays.asList(
                LogEntry.parsed(0, "ERROR", "svc", "12:00", "old"),
                LogEntry.parsed(5, "ERROR", "svc", "12:01", "new")
        );
        List<LogEntry> errors = filter.findErrors(entries);
        assertEquals(5, errors.get(0).getIndex());
        assertEquals(0, errors.get(1).getIndex());
    }

    @Test
    void defaultLoggerNameIsNotAFaultKeyword() {
        LogEntry entry = LogEntry.parsed(1, "INFO", "DefaultDeviceDetectionFacade", "12:00", "started");
        assertFalse(filter.isError(entry));
        assertTrue(filter.isNoise(LogEntry.parsed(1, "DEBUG", "DefaultDeviceDetectionFacade", "12:00", "Detected device [null]")));
    }

    @Test
    void errorCodeZeroIsNotAnError() {
        LogEntry entry = LogEntry.parsed(1, "INFO", "svc", "12:00", "Completed with errorCode=0, no failures");
        assertFalse(filter.isError(entry));
    }

    @Test
    void exceptionClassNamesStillMatch() {
        LogEntry entry = LogEntry.raw(1, "de.hybris.platform.solrfacetsearch.indexer.exceptions.IndexerException: boom");
        assertTrue(filter.isError(entry));
    }

    @Test
    void encodedPasswordWarnAndCronCannotPerformStayEvents() {
        // User decision: these are events, not noise.
        LogEntry warn = LogEntry.parsed(1, "WARN", "ExtensibleItemEJB", "12:00",
                "Error decrypting property 'encodedPassword' of item 1000000000022 - probably not encrypted? Using raw value!");
        assertFalse(filter.isNoise(warn));
        assertTrue(filter.isError(warn));
        LogEntry cron = LogEntry.parsed(2, "ERROR", "Job", "12:01",
                "Cronjob delete-komusOrderIndex-cronJob(1000000000011) cannot be performed yet");
        assertFalse(filter.isNoise(cron));
        assertTrue(filter.isError(cron));
    }

    @Test
    void parsedErrorMentioningAtComIsNotDroppedAsStackTrace() {
        List<LogEntry> entries = Arrays.asList(
                LogEntry.parsed(0, "ERROR", "svc", "12:00", "failed at com.komus.Checkout.placeOrder(Checkout.java:42)"));
        assertEquals(1, filter.findErrors(entries).size());
    }

    @Test
    void deduplicatesNormalizedMessages() {
        List<LogEntry> errors = Arrays.asList(
                LogEntry.parsed(10, "ERROR", "svc", "12:02", "failed order 12345"),
                LogEntry.parsed(5, "ERROR", "svc", "12:01", "failed order 99999"),
                LogEntry.parsed(1, "ERROR", "svc", "12:00", "other problem")
        );

        List<ErrorGroup> groups = filter.deduplicate(errors);
        assertEquals(2, groups.size());

        ErrorGroup first = groups.get(0);
        assertEquals(10, first.getRepresentative().getIndex());
        assertEquals(2, first.getCount());
        assertEquals(1, groups.get(1).getCount());
    }
}

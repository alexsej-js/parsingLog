package com.komus.loganalyzer.output;

import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.LogEntry;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ErrorReportWriterTest {

    @Test
    void buildsEmptyReport() {
        String report = new ErrorReportWriter().buildReport("20260804", 100, Collections.<ErrorGroup>emptyList());
        assertTrue(report.contains("no errors found"));
        assertTrue(report.contains("unique.errors=0"));
    }

    @Test
    void includesDedupCount() {
        ErrorGroup group = new ErrorGroup(
                LogEntry.parsed(3, "ERROR", "svc", "12:00:00", "boom"),
                4);
        String report = new ErrorReportWriter().buildReport("20260804", 50000, Arrays.asList(group));
        assertTrue(report.contains("(x4)"));
        assertTrue(report.contains("Total occurrences (before dedup): 4"));
    }
}

package com.komus.loganalyzer.filter;

import com.komus.loganalyzer.model.Criticality;
import com.komus.loganalyzer.model.LogEntry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CriticalityClassifierTest {

    private LogEntry head(String level, String message) {
        return LogEntry.parsed(1, level, "svc", "12:00", message);
    }

    @Test
    void fatalAndMemoryErrorsAreCritical() {
        assertEquals(Criticality.CRITICAL,
                CriticalityClassifier.classify(head("FATAL", "shutdown"), "", 1));
        assertEquals(Criticality.CRITICAL, CriticalityClassifier.classify(
                head("WARN", "something"), "Caused by: java.lang.OutOfMemoryError: Java heap space", 1));
    }

    @Test
    void errorIsHighAndRepeatedErrorIsCritical() {
        assertEquals(Criticality.HIGH,
                CriticalityClassifier.classify(head("ERROR", "boom"), "", 1));
        assertEquals(Criticality.CRITICAL,
                CriticalityClassifier.classify(head("ERROR", "boom"), "", 3));
    }

    @Test
    void warnIsNormalAndOftenRepeatedWarnIsHigh() {
        assertEquals(Criticality.NORMAL,
                CriticalityClassifier.classify(head("WARN", "careful"), "", 1));
        assertEquals(Criticality.HIGH,
                CriticalityClassifier.classify(head("WARN", "careful"), "", 5));
    }

    @Test
    void labelsAreHumanRussian() {
        assertEquals("Критично", Criticality.CRITICAL.getLabelRu());
        assertEquals("Важно", Criticality.HIGH.getLabelRu());
        assertEquals("Обычное", Criticality.NORMAL.getLabelRu());
    }
}

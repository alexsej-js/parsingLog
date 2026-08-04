package com.komus.loganalyzer.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LogEntryTest {

    @Test
    void normalizeReplacesUuidAndNumbers() {
        String msg = "user 550e8400-e29b-41d4-a716-446655440000 order 123456 failed";
        String key = LogEntry.normalizeMessage(msg);
        assertEquals("user <uuid> order <num> failed", key);
    }
}

package com.komus.loganalyzer.pim;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PimLogParserTest {

    private static final String PIM = String.join("\n",
            "2026-12-17 12:00:01 INFO PimClient Request headers:",
            "Content-Type: application/json",
            "Authorization: Bearer secret-token",
            "Request body: {\"orderId\": 5008172863, \"action\": \"reserve\"}",
            "2026-12-17 12:00:02 INFO PimClient Response status: 200",
            "Response body: {\"result\": \"OK\", \"code\": 0}",
            "2026-12-17 12:01:10 ERROR PimClient Response status: 500",
            "Response body: {\"error\": \"код 500: Informix failure\", \"detail\": {\"retry\": true}}",
            "2026-12-17 12:02:00 WARN PimClient plain message without json or status for order 5008172863",
            "2026-12-17 12:03:00 INFO PimClient HTTP/1.1 400 Bad Request",
            "Request body: {\"orderId\": 42}");

    @Test
    void interfaceNumberOnlyFromExplicitSources() {
        String pim = String.join("\n",
                "{\"@timestamp\":\"2026-12-17T10:00:01Z\",\"message\":{\"interfaceNumber\":42,\"request\":{\"code\":\"773948904\"}}}",
                "{\"@timestamp\":\"2026-12-17T10:00:02Z\",\"message\":\"sent via interface № 17 to PIM\"}",
                "{\"@timestamp\":\"2026-12-17T10:00:03Z\",\"message\":{\"request\":{\"code\": 773948904}}}",
                "2026-12-17 12:00:04 INFO PimClient 2 interface request completed",
                "{\"@timestamp\":\"2026-12-17T10:00:05Z\",\"message\":{\"headers\":{\"X-Interface-Id\":\"23\"}}}");
        List<PimMessage> messages = new PimLogParser().parse(pim);
        assertEquals(5, messages.size());
        assertEquals("42", messages.get(0).getInterfaceNumber()); // JSON key
        assertEquals("17", messages.get(1).getInterfaceNumber()); // raw text "interface № 17"
        assertEquals("", messages.get(2).getInterfaceNumber());   // product code is NOT an interface
        assertEquals("2", messages.get(3).getInterfaceNumber());  // "2 interface request"
        assertEquals("23", messages.get(4).getInterfaceNumber()); // header
    }

    @Test
    void splitsMessagesAndExtractsStatusHeadersAndJson() {
        List<PimMessage> messages = new PimLogParser().parse(PIM);
        assertEquals(5, messages.size());

        PimMessage first = messages.get(0);
        assertEquals("application/json", first.getHeaders().get("Content-Type"));
        assertEquals("***", first.getHeaders().get("Authorization")); // secret masked
        assertEquals(1, first.getJsonBlocks().size());
        assertEquals("Тело запроса", first.getJsonBlocks().get(0).getLabel());
        assertTrue(first.getJsonBlocks().get(0).getPretty().contains("\n"));
        assertEquals("5008172863", first.getJsonBlocks().get(0).getTopLevelPairs().get(0)[1]);

        assertEquals(Integer.valueOf(200), messages.get(1).getStatusCode());
        assertFalse(messages.get(1).isErrorStatus());
        assertEquals("Тело ответа", messages.get(1).getJsonBlocks().get(0).getLabel());

        PimMessage error = messages.get(2);
        assertEquals(Integer.valueOf(500), error.getStatusCode());
        assertTrue(error.isErrorStatus());
        // Numbers in PIM are HTTP statuses / payload values, never order-handbook codes:
        // the parser extracts no handbook matches from PIM at all.

        PimMessage plain = messages.get(3);
        assertFalse(plain.hasStructure());
        assertTrue(plain.getRawText().contains("5008172863"));

        assertEquals(Integer.valueOf(400), messages.get(4).getStatusCode());
        assertTrue(messages.get(4).isErrorStatus());
    }

    private static final String ECS = "{\"@timestamp\":\"2026-12-17T09:55:56.103Z\",\"log.level\": \"INFO\", \"message\":{\"request\":{\"classificationAttribute\":{\"code\":\"99110000\"}},\"headers\":{\"content-type\":\"application/json\",\"postman-token\":\"ae2a74fe-token\",\"host\":\"pim:9002\"},\"httpStatusCode\":400,\"httpMethod\":\"POST\",\"odataResponse\":{\"error\":{\"code\":\"missing_nav_property\",\"message\":{\"lang\":\"en\",\"value\":\"Item referenced by attribute [classificationAttribute] in [ClassAttributeAssignment] item does not exist in the system.\"}}}}}";

    @Test
    void ecsJsonLineIsStructuredIntoStatusHeadersAndBodies() {
        List<PimMessage> messages = new PimLogParser().parse(ECS);
        assertEquals(1, messages.size());
        PimMessage m = messages.get(0);
        assertEquals(Integer.valueOf(400), m.getStatusCode());
        assertTrue(m.isErrorStatus());
        assertEquals("application/json", m.getHeaders().get("content-type"));
        assertEquals("***", m.getHeaders().get("postman-token"));
        assertEquals(2, m.getJsonBlocks().size());
        assertEquals("Тело запроса", m.getJsonBlocks().get(0).getLabel());
        assertEquals("Тело ответа", m.getJsonBlocks().get(1).getLabel());
        assertFalse(m.getErrorTexts().isEmpty());
        assertTrue(m.getErrorTexts().get(0).contains("does not exist in the system"));
    }

    @Test
    void nonJsonAndGarbageDoNotFail() {
        List<PimMessage> messages = new PimLogParser().parse("just a line\n{broken json\nanother");
        assertFalse(messages.isEmpty());
        assertEquals("just a line\n{broken json\nanother", messages.get(0).getRawText());
        assertTrue(new PimLogParser().parse("").isEmpty());
    }
}

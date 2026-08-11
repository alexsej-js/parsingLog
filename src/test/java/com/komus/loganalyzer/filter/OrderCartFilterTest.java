package com.komus.loganalyzer.filter;

import com.komus.loganalyzer.model.LogEntry;
import com.komus.loganalyzer.model.OrderCartKind;
import com.komus.loganalyzer.model.OrderCartLogEntry;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderCartFilterTest {

    private final OrderCartFilter filter = new OrderCartFilter();

    @Test
    void findsOrderByNineDigitId() {
        LogEntry entry = LogEntry.parsed(10, "INFO", "OrderFacade", "12:00",
                "Processing order 204961996 for user");
        List<OrderCartLogEntry> found = filter.findOrderCartLogs(Collections.singletonList(entry));

        assertEquals(1, found.size());
        assertEquals(OrderCartKind.ORDER, found.get(0).getKind());
        assertTrue(found.get(0).getIds().contains("204961996"));
    }

    @Test
    void findsCartByExplicitId() {
        LogEntry entry = LogEntry.parsed(5, "ERROR", "CartService", "12:01",
                "Validation failed cartId=204969372");
        List<OrderCartLogEntry> found = filter.findOrderCartLogs(Collections.singletonList(entry));

        assertEquals(1, found.size());
        assertEquals(OrderCartKind.CART, found.get(0).getKind());
        assertEquals("204969372", found.get(0).getPrimaryId());
    }

    @Test
    void findsStandaloneKomusCode() {
        LogEntry entry = LogEntry.raw(3, "204961996");
        List<OrderCartLogEntry> found = filter.findOrderCartLogs(Collections.singletonList(entry));

        assertEquals(1, found.size());
        assertEquals("204961996", found.get(0).getPrimaryId());
    }

    @Test
    void ignoresUnrelatedLines() {
        LogEntry entry = LogEntry.parsed(1, "INFO", "DeviceFacade", "12:00", "started successfully");
        assertTrue(filter.findOrderCartLogs(Collections.singletonList(entry)).isEmpty());
    }

    @Test
    void sortsNewestFirst() {
        LogEntry older = LogEntry.parsed(1, "INFO", "OrderFacade", "11:00", "order 204961996");
        LogEntry newer = LogEntry.parsed(9, "INFO", "OrderFacade", "12:00", "order 204969372");
        List<OrderCartLogEntry> found = filter.findOrderCartLogs(Arrays.asList(older, newer));

        assertEquals(9, found.get(0).getEntry().getIndex());
        assertEquals(1, found.get(1).getEntry().getIndex());
    }

    @Test
    void classifiesOrderAndCartKeywords() {
        assertEquals(OrderCartKind.ORDER_AND_CART,
                filter.classify("CartService moved cart to order checkout"));
        assertEquals(OrderCartKind.ORDER, filter.classify("OrderModel save failed"));
        assertFalse(filter.isOrderCartRelated("Device detection ok"));
    }
}

package com.komus.loganalyzer.output;

import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.LogEntry;
import com.komus.loganalyzer.model.OrderCartKind;
import com.komus.loganalyzer.model.OrderCartLogEntry;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ErrorReportWriterTest {

    @Test
    void buildsEmptyReport() {
        String report = new ErrorReportWriter().buildReport(
                "2.1",
                "https://l5j-qa-hybris1.komus.net:9002/hac/console/scripting/execute",
                "20260804",
                100,
                Collections.<OrderCartLogEntry>emptyList(),
                Collections.<ErrorGroup>emptyList());
        assertTrue(report.startsWith("=== Отчёт по логам Hybris ==="));
        assertTrue(report.contains("Стенд: 2.1"));
        assertTrue(report.contains("=== ЗАКАЗЫ И КОРЗИНЫ ЭЛИТЫ ==="));
        assertTrue(report.contains("Записей не найдено"));
        assertTrue(report.contains("(ошибок не найдено)"));
        assertTrue(report.contains("Уникальных ошибок: 0"));
    }

    @Test
    void orderCartSectionAfterHeader() {
        OrderCartLogEntry orderLine = new OrderCartLogEntry(
                LogEntry.parsed(100, "INFO", "OrderFacade", "12:00:00", "order 204961996"),
                OrderCartKind.ORDER,
                Arrays.asList("204961996"));
        String report = new ErrorReportWriter().buildReport(
                "1.0",
                "https://u5w-s-hybris1.komus.net:9002/hac/console/scripting/execute",
                "20260804",
                50000,
                Arrays.asList(orderLine),
                Collections.<ErrorGroup>emptyList());

        int header = report.indexOf("=== Отчёт по логам Hybris ===");
        int orderSection = report.indexOf("=== ЗАКАЗЫ И КОРЗИНЫ ЭЛИТЫ ===");
        int errorSection = report.indexOf("=== ОШИБКИ ===");
        assertTrue(header >= 0);
        assertTrue(orderSection > header);
        assertTrue(errorSection > orderSection);
        assertTrue(report.contains("Стенд: 1.0"));
        assertTrue(report.contains("--- ID: 204961996"));
        assertTrue(report.contains("[ЗАКАЗ]"));
    }

    @Test
    void criticalGroupHasTextMarkerAndExplanation() {
        ErrorGroup group = new ErrorGroup(
                LogEntry.parsed(3, "ERROR", "svc", "12:00:00", "boom"),
                3, "", java.util.Collections.<String>emptyList(),
                com.komus.loganalyzer.model.Criticality.CRITICAL, "Всё сломалось повторяется");
        String report = new ErrorReportWriter().buildReport(
                null, null, "20260804", 50000,
                Collections.<OrderCartLogEntry>emptyList(),
                Arrays.asList(group));
        assertTrue(report.contains("[КРИТИЧНО] (x3)"));
        assertTrue(report.contains("Что произошло: Всё сломалось повторяется"));
    }

    @Test
    void includesDedupCount() {
        ErrorGroup group = new ErrorGroup(
                LogEntry.parsed(3, "ERROR", "svc", "12:00:00", "boom"),
                4);
        String report = new ErrorReportWriter().buildReport(
                null,
                null,
                "20260804",
                50000,
                Collections.<OrderCartLogEntry>emptyList(),
                Arrays.asList(group));
        assertTrue(report.contains("(x4)"));
        assertTrue(report.contains("Всего вхождений (до группировки): 4"));
    }
}

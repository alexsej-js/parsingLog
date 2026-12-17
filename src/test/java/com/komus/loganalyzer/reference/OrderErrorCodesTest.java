package com.komus.loganalyzer.reference;

import com.komus.loganalyzer.config.AppConfig;
import com.komus.loganalyzer.filter.CriticalityClassifier;
import com.komus.loganalyzer.filter.OrderCartFilter;
import com.komus.loganalyzer.model.Criticality;
import com.komus.loganalyzer.model.LogEntry;
import com.komus.loganalyzer.service.LogAnalysisResult;
import com.komus.loganalyzer.service.LogAnalysisService;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderErrorCodesTest {

    private final OrderErrorCodes codes = OrderErrorCodes.defaults();

    @Test
    void handbookLoadsCompletelyIncludingNegativeCodes() {
        assertEquals(95, codes.size());
        assertTrue(codes.textsFor(-24).get(0).contains("Отгрузка заказов"));
        assertTrue(codes.textsFor(500).get(0).contains("Informix"));
        assertTrue(codes.textsFor(900).get(0).contains("Элита"));
        assertTrue(codes.textsFor(9000).get(0).contains("Элит"));
    }

    @Test
    void duplicatedCodePrefixInTextIsStripped() {
        assertEquals("Не найден заказ для sap_ord.apch_id", codes.textsFor(3071).get(0));
        assertEquals("Пустой POST!", codes.textsFor(3074).get(0));
    }

    @Test
    void recognizesRepresentativeCodesAsTokens() {
        assertEquals(-24, codes.findIn("ответ ИС: код -24, отказ").get(0).getCode());
        assertEquals(63, codes.findIn("Ошибка заказа, код 63").get(0).getCode());
        assertEquals(4063, codes.findIn("Ошибка заказа, код 4063").get(0).getCode());
        assertEquals(900, codes.findIn("Таймаут ИС, код 900").get(0).getCode());
        assertTrue(codes.findIn("Таймаут ИС, код 900").get(0).format().contains("Код 900:"));
    }

    @Test
    void code58KeepsBothTextsAndResolvesByContext() {
        assertEquals(2, codes.textsFor(58).size());
        assertEquals(2, codes.findIn("код 58").get(0).getTexts().size());
        List<ErrorCodeMatch> cancel = codes.findIn("код 58: заявка отменена частично по позициям");
        assertEquals(1, cancel.get(0).getTexts().size());
        assertTrue(cancel.get(0).getTexts().get(0).contains("отменена"));
        List<ErrorCodeMatch> delivery = codes.findIn("код 58, создана заявка на доставку, вернуть строки");
        assertEquals(1, delivery.get(0).getTexts().size());
        assertTrue(delivery.get(0).getTexts().get(0).contains("Создана заявка"));
    }

    @Test
    void noFalsePositivesInsidePkDatesTimesAndLongerNumbers() {
        assertTrue(codes.findIn("PK 10809396985901 от 2026/12/17 08:30:11, order 204961996").isEmpty());
        assertTrue(codes.findIn("время 12:47, дата 17.12.2026, код1500 и 158").isEmpty());
        assertTrue(codes.findIn("просто число 47 в конце предложения.").size() == 1);
    }

    @Test
    void severeCodesRaiseNormalToHighOnly() {
        LogEntry warn = LogEntry.parsed(1, "WARN", "svc", "12:00", "таймаут внешней системы");
        assertEquals(Criticality.HIGH,
                CriticalityClassifier.classify(warn, "", 1, Arrays.asList(900)));
        assertEquals(Criticality.HIGH,
                CriticalityClassifier.classify(warn, "", 1, Arrays.asList(500)));
        assertEquals(Criticality.NORMAL,
                CriticalityClassifier.classify(warn, "", 1, Arrays.asList(63)));
        assertEquals(Criticality.HIGH, CriticalityClassifier.classify(
                LogEntry.parsed(1, "ERROR", "svc", "12:00", "boom"), "", 1, Arrays.asList(500)));
    }

    @Test
    void codeAloneDoesNotMakeLineOrderRelated() {
        List<LogEntry> entries = Arrays.asList(
                LogEntry.parsed(1, "INFO", "svc", "12:00", "получен ответ, код 500 внутри"));
        assertTrue(new OrderCartFilter().findOrderCartLogs(entries).isEmpty());
    }

    @Test
    void decodingAppearsInReportForErrorsAndOrders() {
        AppConfig config = AppConfig.builder()
                .standCode("1.0").hacUrl("https://example/hac")
                .username("u").password("p").tailLines(100).logDate("20260804").build();
        String log = String.join("\n",
                "ERROR | OrderService | t | 2026-08-04 12:00:01.123 | Заказ заблокирован, код 3031",
                "INFO | OrderFacade | t | 2026-08-04 12:00:02.123 | order 204961996 не найден товар, код 63");
        LogAnalysisResult result = new LogAnalysisService().analyze(log, config, true, true);
        assertTrue(result.getReportText().contains("Код 3031: Заказ заблокирован"));
        assertTrue(result.getReportText().contains("Код 63: Не найден товар на складе"));
        assertFalse(result.getOrderCartLogs().isEmpty());
        assertEquals(63, result.getOrderCartLogs().get(0).getCodeMatches().get(0).getCode());
    }
}

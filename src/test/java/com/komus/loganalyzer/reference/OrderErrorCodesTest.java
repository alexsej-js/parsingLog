package com.komus.loganalyzer.reference;

import com.komus.loganalyzer.config.AppConfig;
import com.komus.loganalyzer.filter.CriticalityClassifier;
import com.komus.loganalyzer.filter.OrderCartFilter;
import com.komus.loganalyzer.model.Criticality;
import com.komus.loganalyzer.model.LogEntry;
import com.komus.loganalyzer.service.LogAnalysisResult;
import com.komus.loganalyzer.service.LogAnalysisService;
import com.komus.loganalyzer.config.StandCatalog;
import com.komus.loganalyzer.web.WebPageRenderer;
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
        // Conservative context rule (replaces the old bare-number expectation):
        // a number without an explicit "код"/code marker is never an Elite code.
        assertTrue(codes.findIn("просто число 47 в конце предложения.").isEmpty());
        assertTrue(codes.findIn("ошибка 3031 без маркера").isEmpty());
        assertEquals(3031, codes.findIn("ошибка, код 3031").get(0).getCode());
        assertEquals(500, codes.findIn("errorCode=500").get(0).getCode());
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

    @Test
    void redisCrossslotIncidentGetsNoHandbookCodesAnywhere() {
        // Live user example: a Redis cache incident whose stack trace contains
        // .java:58 / .java:54 line numbers and a jedis-3.8.0 version must not be
        // decoded as Elite order codes 58/54 (or any others).
        AppConfig config = AppConfig.builder()
                .standCode("1.0").hacUrl("https://example/hac")
                .username("u").password("p").tailLines(100).logDate("20261216").build();
        String log = String.join("\n",
                "ERROR | KomusRedisCacheHandler | main | 2026-12-16 17:53:20.857 | Can't clear the cache due to the following error: CROSSSLOT Keys in request don't hash to the same slot",
                "redis.clients.jedis.exceptions.JedisDataException: CROSSSLOT Keys in request don't hash to the same slot",
                "\tat redis.clients.jedis.Protocol.processError(Protocol.java:142) ~[jedis-3.8.0.jar:?]",
                "\tat com.komus.cache.KomusRedisCacheHandler.clear(KomusRedisCacheHandler.java:58) ~[komus.jar:?]",
                "\tat com.komus.cache.CacheFacade.evict(CacheFacade.java:54) ~[komus.jar:?]");
        LogAnalysisResult result = new LogAnalysisService().analyze(log, config, true, true);

        assertFalse(result.getErrorGroups().isEmpty());
        assertTrue(result.getErrorGroups().get(0).getCodeMatches().isEmpty(),
                "stack-trace numbers must not become handbook codes: "
                        + result.getErrorGroups().get(0).getCodeMatches());
        assertFalse(result.getReportText().contains("Код 58"));
        assertFalse(result.getReportText().contains("Код 54"));
        assertFalse(result.getReportText().contains("Чужой заказ"));

        WebPageRenderer.FormState form = new WebPageRenderer.FormState();
        form.stand = "1.0"; form.username = "u"; form.tail = "100"; form.date = "2026-12-16";
        String html = WebPageRenderer.render(StandCatalog.defaults(), form, result, "u", null, null, false);
        assertFalse(html.contains("Код 58"));
        assertFalse(html.contains("Код 54"));
        assertTrue(html.contains("CROSSSLOT"));
    }
}

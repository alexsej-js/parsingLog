package com.komus.loganalyzer.web;

import com.komus.loganalyzer.config.AppConfig;
import com.komus.loganalyzer.config.StandCatalog;
import com.komus.loganalyzer.service.LogAnalysisResult;
import com.komus.loganalyzer.service.LogAnalysisService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PimStructuredRenderTest {

    private WebPageRenderer.FormState form() {
        WebPageRenderer.FormState f = new WebPageRenderer.FormState();
        f.stand = "1.0";
        f.tail = "5000";
        f.date = "2026-12-17";
        return f;
    }

    @Test
    void rendersStructuredPimWithHighlightedErrorStatusAndCorrelation() {
        AppConfig config = AppConfig.builder()
                .standCode("1.0").hacUrl("https://example/hac/console/scripting/execute")
                .username("alice").password("pw").tailLines(100).logDate("20261217").build();
        String mainLog = "ERROR | svc | t | 2026-12-17 12:00:01.123 | Order failed java.lang.IllegalStateException код 500: Informix";
        String pim = String.join("\n",
                "2026-12-17 12:00:01 INFO PimClient Request headers:",
                "Content-Type: application/json",
                "Request body: {\"orderId\": 5008172863}",
                "2026-12-17 12:00:02 ERROR PimClient Response status: 500",
                "Response body: {\"error\": \"java.lang.IllegalStateException код 500: Informix failure\"}",
                "2026-12-17 12:00:03 INFO PimClient Response status: 200 everything fine");
        LogAnalysisResult result = new LogAnalysisService().analyze(mainLog, config, true, true)
                .withPim(pim, "");
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), result, "alice", null, null, false);

        assertTrue(html.contains("3 сообщений")); // counter stays in the accordion header
        assertFalse(html.contains("Сообщений PIM:"));
        assertFalse(html.contains("Строки — от свежих к старым"));
        assertTrue(html.contains("badge badge-status-err\">HTTP 500</span>"));
        assertTrue(html.contains("badge badge-status-ok\">HTTP 200</span>"));
        assertTrue(html.contains("<table class=\"kv\""));
        assertTrue(html.contains("Тело запроса"));
        assertTrue(html.contains("Ошибка/исключение из основного лога"));
        assertTrue(html.contains("есть в основном логе"));
        assertTrue(html.contains("одинаковое исключение IllegalStateException"));
        assertTrue(html.contains("Код 500:")); // main log still decodes handbook codes
        assertFalse(html.contains("из справочника")); // PIM never links via the handbook
        assertFalse(html.contains("общий код ошибки"));
        assertTrue(html.contains("Показать исходный PIM-лог целиком"));
        assertFalse(html.contains("secret"));
    }
}

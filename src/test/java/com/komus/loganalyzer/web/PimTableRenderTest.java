package com.komus.loganalyzer.web;

import com.komus.loganalyzer.config.AppConfig;
import com.komus.loganalyzer.config.StandCatalog;
import com.komus.loganalyzer.service.LogAnalysisResult;
import com.komus.loganalyzer.service.LogAnalysisService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PimTableRenderTest {

    private WebPageRenderer.FormState form() {
        WebPageRenderer.FormState f = new WebPageRenderer.FormState();
        f.stand = "1.0"; f.tail = "5000"; f.date = "2026-12-17";
        return f;
    }

    private AppConfig config() {
        return AppConfig.builder().standCode("1.0")
                .hacUrl("https://example/hac/console/scripting/execute")
                .username("u").password("pw").tailLines(100).logDate("20261217").build();
    }

    private static String tbody(String html) {
        return html.substring(html.indexOf("<tbody>"), html.indexOf("</tbody>"));
    }

    @Test
    void rowsAreNewestFirstOneRowPerRequest() {
        String pim = String.join("\n",
                "2026-12-17 12:00:01 INFO PimClient first request",
                "2026-12-17 12:05:00 INFO PimClient freshest request",
                "2026-12-17 12:03:00 INFO PimClient middle request");
        LogAnalysisResult result = new LogAnalysisService().analyze(
                "INFO | svc | t | 2026-12-17 12:00:00.000 | ok", config(), true, true)
                .withPim(pim, "");
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), result, "u", null, null, false);
        String body = tbody(html);
        assertEquals(3, body.split("<tr").length - 1);
        assertTrue(body.indexOf("12:05:00") < body.indexOf("12:03:00"));
        assertTrue(body.indexOf("12:03:00") < body.indexOf("12:00:01"));
        assertTrue(html.contains("Ошибка/исключение из основного лога"));
        assertTrue(html.contains("<th scope=\"col\">Интерфейс</th>"));
        assertFalse(html.contains("<th scope=\"col\">Запрос</th>"));
        assertFalse(html.contains("Сообщений PIM:"));
        assertFalse(html.contains("Строки — от свежих к старым"));
        assertTrue(html.contains("3 сообщений")); // counter in the accordion header
        assertTrue(html.contains("class=\"pim-scroll\"")); // horizontal+vertical scroll wrapper
        assertTrue(html.contains(".pim-scroll{overflow:auto"));
        assertTrue(html.contains("position:sticky")); // sticky table header
        assertTrue(html.contains(".page{max-width:1440px")); // wider working block
        // No correlations in this fixture: the error column shows a dash.
        assertTrue(body.contains("<td>—</td>"));
    }

    @Test
    void interfaceColumnShowsExplicitNumberOrDash() {
        String pim = String.join("\n",
                "{\"@timestamp\":\"2026-12-17T10:00:01Z\",\"message\":{\"interfaceNumber\":42,\"httpMethod\":\"POST\",\"httpStatusCode\":200}}",
                "2026-12-17 12:01:00 INFO PimClient plain request without any interface");
        LogAnalysisResult result = new LogAnalysisService().analyze(
                "INFO | svc | t | 2026-12-17 12:00:00.000 | ok", config(), true, true)
                .withPim(pim, "");
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), result, "u", null, null, false);
        String body = tbody(html);
        assertTrue(body.contains("<td>42</td>"));
        assertTrue(body.contains("<td>—</td>")); // no interface (and no link) on the plain row
    }

    @Test
    void linkedRowShowsMainLogExceptionUnlinkedShowsDash() {
        String main = "ERROR | svc | t | 2026-12-17 12:55:56.104 | Handling exception class "
                + "de.hybris.platform.inboundservices.persistence.CannotCreateReferencedItemException: "
                + "Item referenced by attribute [classificationAttribute] in [ClassAttributeAssignment] "
                + "item does not exist in the system.";
        String pim = String.join("\n",
                "{\"@timestamp\":\"2026-12-17T09:55:56.103Z\",\"message\":{\"request\":{\"classificationAttribute\":{\"code\":\"99110000\"}},"
                        + "\"headers\":{\"content-type\":\"application/json\"},\"httpStatusCode\":400,\"httpMethod\":\"POST\","
                        + "\"odataResponse\":{\"error\":{\"message\":{\"value\":\"Item referenced by attribute [classificationAttribute] "
                        + "in [ClassAttributeAssignment] item does not exist in the system.\"}}}}}",
                "2026-12-17 12:01:00 INFO PimClient unrelated plain request");
        LogAnalysisResult result = new LogAnalysisService().analyze(main, config(), true, true)
                .withPim(pim, "");
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), result, "u", null, null, false);
        String body = tbody(html);
        assertTrue(body.contains("есть в основном логе"));
        assertTrue(body.contains("CannotCreateReferencedItemException"));
        assertTrue(body.contains("общий текст ошибки"));
        assertTrue(body.contains("<td>—</td>")); // the unrelated row
        // Row details keep headers and bodies.
        assertTrue(body.contains("Заголовки"));
        assertTrue(body.contains("Тело запроса"));
        assertTrue(body.contains("Тело ответа"));
        assertTrue(body.contains("POST"));
        assertTrue(html.contains("Показать исходный PIM-лог целиком"));
    }
}

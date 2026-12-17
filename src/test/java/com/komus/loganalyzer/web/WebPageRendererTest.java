package com.komus.loganalyzer.web;

import com.komus.loganalyzer.config.AppConfig;
import com.komus.loganalyzer.config.StandCatalog;
import com.komus.loganalyzer.service.LogAnalysisResult;
import com.komus.loganalyzer.service.LogAnalysisService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebPageRendererTest {

    private WebPageRenderer.FormState form() {
        WebPageRenderer.FormState f = new WebPageRenderer.FormState();
        f.stand = "1.0";
        f.username = "alice";
        f.tail = "5000";
        f.date = "2026-12-16";
        return f;
    }

    @Test
    void rendersGroupedAccessibleFormWithoutPasswordValue() {
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), null, null, null, null, false);
        assertTrue(html.contains("<fieldset>"));
        assertTrue(html.contains("Стенд"));
        assertTrue(html.contains("Доступ к HAC"));
        assertTrue(html.contains("Параметры лога"));
        assertTrue(html.contains("<label for=\"stand\">"));
        assertTrue(html.contains("<label for=\"username\">"));
        assertTrue(html.contains("<label for=\"password\">"));
        assertTrue(html.contains("type=\"password\""));
        assertTrue(html.contains("id=\"togglePassword\""));
        assertTrue(html.contains("aria-describedby=\"passHint\""));
        assertTrue(html.contains("Забрать и распарсить"));
        assertFalse(html.contains("http://cdn"));
        assertFalse(html.contains("https://cdn"));
    }

    @Test
    void standSelectListsM2hQaStands() {
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), null, null, null, null, false);
        assertTrue(html.contains("<option value=\"m2h-qa-hybris1\""));
        assertTrue(html.contains("m2h-qa-hybris1 — https://m2h-qa-hybris1.komus.net:9002"));
        assertTrue(html.contains("<option value=\"m2h-qa-hybris2\""));
        assertTrue(html.contains("m2h-qa-hybris2 — https://m2h-qa-hybris2.komus.net:9002"));
    }

    @Test
    void resultBlocksAreAccordionsWithErrorsOpenByDefault() {
        AppConfig config = AppConfig.builder()
                .standCode("1.0").hacUrl("https://example/hac/console/scripting/execute")
                .username("alice").password("pw").tailLines(100).logDate("20260804").build();
        LogAnalysisResult result = new LogAnalysisService().analyze(String.join("\n",
                "ERROR | OrderService | t | 2026-08-04 12:00:01.123 | Заказ заблокирован, код 3031",
                "INFO | OrderFacade | t | 2026-08-04 12:00:02.123 | order 204961996 не найден товар, код 63"),
                config, true, true).withPim("2026-12-17 12:00:01 INFO PimClient plain", "");
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), result, "alice", null, null, false);
        assertTrue(html.contains("<details class=\"accordion\" open><summary class=\"accordion-head\">Ошибки"));
        assertTrue(html.contains("<details class=\"accordion\"><summary class=\"accordion-head\">Заказы и корзины"));
        assertTrue(html.contains("<details class=\"accordion card\"><summary class=\"accordion-head\" id=\"pimTitle\">Логи PIM"));
        // Stats and downloads stay outside/above the accordions.
        assertTrue(html.indexOf("Скачать error_logs_*.txt") < html.indexOf("<details class=\"accordion\" open>"));
        assertTrue(html.indexOf("class=\"stats\"") < html.indexOf("<details class=\"accordion\" open>"));
        // The summary marker is custom-drawn inside the header, never outside the block:
        assertTrue(html.contains("summary.accordion-head::-webkit-details-marker{display:none}"));
        assertTrue(html.contains("summary.accordion-head::before"));
        assertFalse(html.contains("list-style-position:outside"));
    }

    @Test
    void rendersResultStatsAndEscapesLogText() {
        AppConfig config = AppConfig.builder()
                .standCode("1.0").hacUrl("https://example/hac/console/scripting/execute")
                .username("alice").password("pw").tailLines(100).logDate("20260804").build();
        LogAnalysisResult result = new LogAnalysisService().analyze(
                "ERROR | svc | t | 2026-08-04 12:00:01.123 | boom <script>alert(1)</script>",
                config, true, true);
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), result, "alice", null, null, false);
        assertTrue(html.contains("class=\"stats\""));
        assertTrue(html.contains("Всего строк"));
        assertTrue(html.contains("Скачать error_logs_*.txt"));
        assertTrue(html.contains("&lt;script&gt;"));
        assertFalse(html.contains("<script>alert(1)</script> boom"));
        assertFalse(html.contains("<script>alert(1)"));
    }

    @Test
    void criticalGroupsAreHighlightedAndCounted() {
        String log = String.join("\n",
                "ERROR | svc | t | 2026-08-04 12:00:01.123 | boom failed",
                "ERROR | svc | t | 2026-08-04 12:00:02.123 | boom failed",
                "ERROR | svc | t | 2026-08-04 12:00:03.123 | boom failed");
        AppConfig config = AppConfig.builder()
                .standCode("1.0").hacUrl("https://example/hac/console/scripting/execute")
                .username("alice").password("pw").tailLines(100).logDate("20260804").build();
        LogAnalysisResult result = new LogAnalysisService().analyze(log, config, true, true);
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), result, "alice", null, null, false);
        assertTrue(html.contains("badge-critical"));
        assertTrue(html.contains("КРИТИЧНО"));
        assertTrue(html.contains("Критичных групп ошибок"));
        assertTrue(html.contains("Что произошло:"));
    }

    @Test
    void rawLogButtonOnlyWhenRawLogExists() {
        AppConfig config = AppConfig.builder()
                .standCode("1.0").hacUrl("https://example/hac/console/scripting/execute")
                .username("alice").password("pw").tailLines(100).logDate("20260804").build();
        LogAnalysisResult withRaw = new LogAnalysisService().analyze(
                "ERROR | svc | t | 2026-08-04 12:00:01.123 | boom", config, true, true);
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), withRaw, "alice", null, null, false);
        assertTrue(html.contains("href=\"/download-raw\""));
        assertTrue(html.contains("Скачать исходный лог"));

        LogAnalysisResult empty = new LogAnalysisService().analyze("", config, true, true);
        String emptyHtml = WebPageRenderer.render(StandCatalog.defaults(), form(), empty, "alice", null, null, false);
        assertFalse(emptyHtml.contains("/download-raw"));
    }

    @Test
    void orderErrorCodeDecodingShowsInUi() {
        AppConfig config = AppConfig.builder()
                .standCode("1.0").hacUrl("https://example/hac/console/scripting/execute")
                .username("alice").password("pw").tailLines(100).logDate("20260804").build();
        LogAnalysisResult result = new LogAnalysisService().analyze(
                "ERROR | OrderService | t | 2026-08-04 12:00:01.123 | Заказ заблокирован, код 3031",
                config, true, true);
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), result, "alice", null, null, false);
        assertTrue(html.contains("Код 3031: Заказ заблокирован"));
    }

    @Test
    void pimBlockIsSeparateAndShowsErrorCalmly() {
        AppConfig config = AppConfig.builder()
                .standCode("1.0").hacUrl("https://example/hac/console/scripting/execute")
                .username("alice").password("pw").tailLines(100).logDate("20261217").build();
        LogAnalysisResult withPim = new LogAnalysisService().analyze(
                "ERROR | svc | t | 2026-08-04 12:00:01.123 | boom", config, true, true)
                .withPim("PIM raw line", "");
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), withPim, "alice", null, null, false);
        assertTrue(html.contains("Логи PIM"));
        assertTrue(html.contains("PIM raw line"));

        LogAnalysisResult pimFailed = new LogAnalysisService().analyze(
                "ERROR | svc | t | 2026-08-04 12:00:01.123 | boom", config, true, true)
                .withPim("", "Field outputText is empty. Log file may be missing for date 20261217");
        String failedHtml = WebPageRenderer.render(StandCatalog.defaults(), form(), pimFailed, "alice", null, null, false);
        assertTrue(failedHtml.contains("PIM-лог за выбранную дату пуст"));
        assertTrue(failedHtml.contains("Всего строк"));
    }

    @Test
    void errorAndInfoHaveAlertRoles() {
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), null, null,
                "Что-то пошло не так", "Готово", true);
        assertTrue(html.contains("role=\"alert\""));
        assertTrue(html.contains("Что-то пошло не так"));
        assertTrue(html.contains("role=\"status\""));
        assertTrue(html.contains("проверка SSL отключена"));
    }
}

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
        f.tail = "5000";
        f.date = "2026-12-16";
        return f;
    }

    @Test
    void rendersGroupedAccessibleFormWithoutCredentialFields() {
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), null, null, null, null, false);
        assertTrue(html.contains("<fieldset>"));
        assertTrue(html.contains("Стенд"));
        assertFalse(html.contains(">Доступ к HAC<"));
        assertTrue(html.contains("Параметры лога"));
        assertTrue(html.contains("<label for=\"stand\">"));
        assertFalse(html.contains("name=\"username\""));
        assertFalse(html.contains("name=\"password\""));
        assertFalse(html.contains("type=\"password\""));
        assertFalse(html.contains("togglePassword"));
        assertTrue(html.contains("config.properties"));
        assertTrue(html.contains("Забрать и распарсить"));
        assertFalse(html.contains("http://cdn"));
        assertFalse(html.contains("https://cdn"));
    }

    @Test
    void multiNodeResultShowsTeamStandNodesAndPimNode() {
        LogAnalysisResult base = new LogAnalysisResult("1.0",
                "https://u5w-s-hybris1.komus.net:9002/hac/console/scripting/execute",
                "20261217", 5000, 12, 1,
                java.util.Collections.<com.komus.loganalyzer.model.ErrorGroup>emptyList(),
                java.util.Collections.<com.komus.loganalyzer.model.OrderCartLogEntry>emptyList(),
                "report", "raw", System.currentTimeMillis());
        LogAnalysisResult r = base.withNodes(java.util.Arrays.asList(
                new LogAnalysisResult.NodeInfo(1, "нода 1 · https://u5w-s-hybris1.komus.net:9002", true, 10, ""),
                new LogAnalysisResult.NodeInfo(2, "нода 2 · https://u5w-s-hybris2.komus.net:9002", false, 0, "HAC HTTP 500")))
                .withPim("pim text", "").withPimNode("нода 1 · https://u5w-s-hybris1.komus.net:9002");
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), r, null, null, null, false);
        assertTrue(html.contains("Стенд: <strong>Stage</strong>"));
        assertTrue(html.contains("Ноды стенда:"));
        assertTrue(html.contains("получено строк: 10"));
        assertTrue(html.contains("недоступна"));
        assertTrue(html.contains("PIM взят с ноды: нода 1"));
    }

    @Test
    void noServiceBlurbsAndUniformButtons() {
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), null, null, null, null, false);
        assertFalse(html.contains("Заберите хвост лога"));
        assertFalse(html.contains("Учётка HAC из локального"));
        assertFalse(html.contains("class=\"subtitle\""));
        assertFalse(html.contains("имеет право выполнять Groovy"));
        // Uniform action buttons: same min size via one shared .btn rule.
        assertTrue(html.contains("min-width:232px;min-height:46px"));
        assertTrue(html.contains("id=\"runBtn\""));
        assertTrue(html.contains("Выйти/Сбросить сессию"));
        // SSL-off warning (a different, conditional alert) still exists in the code path.
        String insecure = WebPageRenderer.render(StandCatalog.defaults(), form(), null, null, null, null, true);
        assertTrue(insecure.contains("проверка SSL отключена"));
        // Download actions are .btn too, so they share the same uniform size.
        LogAnalysisResult r = new LogAnalysisResult("1.0",
                "https://example/hac/console/scripting/execute", "20261217", 100, 3, 0,
                java.util.Collections.<com.komus.loganalyzer.model.ErrorGroup>emptyList(),
                java.util.Collections.<com.komus.loganalyzer.model.OrderCartLogEntry>emptyList(),
                "report", "raw", System.currentTimeMillis());
        String withResult = WebPageRenderer.render(StandCatalog.defaults(), form(), r, null, null, null, false);
        assertTrue(withResult.contains("<a class=\"btn btn-primary\" href=\"/download\">"));
        assertTrue(withResult.contains("<a class=\"btn btn-ghost\" href=\"/download-raw\">"));
    }

    @Test
    void standSelectListsM2hQaStands() {
        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), null, null, null, null, false);
        assertTrue(html.contains("<option value=\"m2h-qa-hybris1\""));
        assertTrue(html.contains("VIP — https://m2h-qa-hybris1.komus.net:9002"));
        assertTrue(html.contains("<option value=\"m2h-qa-hybris2\""));
        assertTrue(html.contains("VIP · нода 2 — https://m2h-qa-hybris2.komus.net:9002"));
        assertTrue(html.contains("Stage — https://u5w-s-hybris1.komus.net:9002 · нод: 4 (склейка)"));
        assertTrue(html.contains("Stage2 — https://f1o-s-hybris1.komus.net:9002 · нод: 4 (склейка)"));
        assertTrue(html.contains("Stage2 · нода 2 — https://f1o-s-hybris2.komus.net:9002"));
        assertTrue(html.contains("Stage2 · нода 3 — https://f1o-s-hybris3.komus.net:9002"));
        assertTrue(html.contains("Stage2 · нода 4 — https://f1o-s-hybris4.komus.net:9002"));
        assertTrue(html.contains("777 — https://l5j-qa-hybris1.komus.net:9002"));
        assertTrue(html.contains("Корзина и чекаут — https://s1q-qa-hybris1.komus.net:9002"));
        assertTrue(html.contains("Корзина и чекаут · нода 2 — https://s1q-qa-hybris2.komus.net:9002"));
        assertFalse(html.contains("s1q-dev"));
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
    void errorGroupExpandsToFullTextAndHasCopyButton() {
        // >170 chars of letters — explainer fallback truncates it (Java 8: no String.repeat)
        StringBuilder tailBuilder = new StringBuilder();
        for (int i = 0; i < 30; i++) {
            tailBuilder.append("abcdefghij");
        }
        String tail = tailBuilder.toString();
        String log = String.join("\n",
                "ERROR | svc | t | 2026-08-04 12:00:01.123 | java.lang.IllegalStateException: Failed Authentication " + tail,
                "\tat com.example.Foo.bar(Foo.java:42)",
                "Caused by: java.lang.IllegalStateException: root " + tail);
        AppConfig config = AppConfig.builder()
                .standCode("1.0").hacUrl("https://example/hac/console/scripting/execute")
                .username("alice").password("pw").tailLines(100).logDate("20260804").build();
        LogAnalysisResult result = new LogAnalysisService().analyze(log, config, true, true);
        assertFalse(result.getErrorGroups().isEmpty());
        com.komus.loganalyzer.model.ErrorGroup g = result.getErrorGroups().get(0);
        assertTrue(g.getExplanation().endsWith("…"), g.getExplanation()); // collapsed stays truncated
        assertTrue(g.getFullExplanation().length() > g.getExplanation().length());
        assertFalse(g.getFullExplanation().endsWith("…"));

        String html = WebPageRenderer.render(StandCatalog.defaults(), form(), result, "alice", null, null, false);
        assertTrue(html.contains("class=\"egroup\""));
        assertTrue(html.contains("onclick=\"copyErrorGroup(this)\""));
        assertTrue(html.contains("aria-label=\"Копировать группу ошибок\""));
        assertTrue(html.contains("<summary>Показать полностью</summary>"));
        assertTrue(html.contains("class=\"egroup-full\""));
        assertTrue(html.contains("Первое вхождение, все строки"));
        assertTrue(html.contains("at com.example.Foo.bar(Foo.java:42)"));
        // Full (untruncated) text is inside the expandable block.
        int full = html.indexOf("egroup-full");
        assertTrue(html.substring(full).contains(tail));
        // Shortened explanation still shown collapsed.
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

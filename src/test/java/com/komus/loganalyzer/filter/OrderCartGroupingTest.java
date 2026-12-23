package com.komus.loganalyzer.filter;

import com.komus.loganalyzer.config.AppConfig;
import com.komus.loganalyzer.config.StandCatalog;
import com.komus.loganalyzer.model.LogEntry;
import com.komus.loganalyzer.model.OrderCartGroup;
import com.komus.loganalyzer.model.OrderCartLogEntry;
import com.komus.loganalyzer.service.LogAnalysisResult;
import com.komus.loganalyzer.service.LogAnalysisService;
import com.komus.loganalyzer.web.WebPageRenderer;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderCartGroupingTest {

    private static List<OrderCartGroup> groups() {
        List<LogEntry> entries = Arrays.asList(
                LogEntry.parsed(1, "INFO", "CartService", "2026-12-17 12:00:01", "cartId=111000 создана"),
                LogEntry.parsed(2, "INFO", "CartService", "2026-12-17 12:00:02", "cartId=222000 создана"),
                LogEntry.parsed(3, "ERROR", "OrderService", "2026-12-17 12:00:03",
                        "orderId=111000 создан, код 3031"),
                LogEntry.parsed(4, "ERROR", "OrderService", "2026-12-17 12:00:04",
                        "orderId=333000 ошибка at com.Foo.bar(Foo.java:54) ~[jedis-3.8.0.jar]"),
                LogEntry.parsed(5, "INFO", "CartService", "2026-12-17 12:00:05", "cartId=222000 обновлена"));
        List<OrderCartLogEntry> logs = new OrderCartFilter().findOrderCartLogs(entries);
        return OrderCartGroup.group(logs);
    }

    private static OrderCartGroup byId(List<OrderCartGroup> groups, String id) {
        for (OrderCartGroup g : groups) {
            if (id.equals(g.getId())) {
                return g;
            }
        }
        throw new AssertionError("no group " + id);
    }

    @Test
    void groupsByEntityWithCodesAndReachedOrderDetection() {
        List<OrderCartGroup> groups = groups();
        assertEquals(3, groups.size());

        OrderCartGroup reached = byId(groups, "111000");
        assertTrue(reached.hasOrder());
        assertTrue(reached.hasCart());
        assertFalse(reached.isCartWithoutOrder());
        assertEquals(1, reached.getCodeMatches().size());
        assertEquals(3031, reached.getCodeMatches().get(0).getCode());

        OrderCartGroup stranded = byId(groups, "222000");
        assertTrue(stranded.isCartWithoutOrder());
        assertEquals(2, stranded.getEntries().size());

        // Bare numbers (.java:54, version) are not Elite codes (explicit-marker rule).
        assertTrue(byId(groups, "333000").getCodeMatches().isEmpty());
    }

    @Test
    void badgeAndMarkerAppearInUiAndReport() {
        AppConfig config = AppConfig.builder()
                .standCode("1.0").hacUrl("https://example/hac/console/scripting/execute")
                .username("u").password("pw").tailLines(100).logDate("20261217").build();
        String log = String.join("\n",
                "INFO | CartService | t | 2026-12-17 12:00:01.000 | cartId=222000 создана",
                "ERROR | OrderService | t | 2026-12-17 12:00:03.000 | orderId=111000 создан, код 3031",
                "INFO | CartService | t | 2026-12-17 12:00:02.000 | cartId=111000 создана");
        LogAnalysisResult result = new LogAnalysisService().analyze(log, config, true, true);

        WebPageRenderer.FormState form = new WebPageRenderer.FormState();
        form.stand = "1.0"; form.tail = "100"; form.date = "2026-12-17";
        String html = WebPageRenderer.render(StandCatalog.defaults(), form, result, "u", null, null, false);
        assertTrue(html.contains("Заказы и корзины Элиты"));
        assertTrue(html.contains("Заказы (групп: 1)"));
        assertTrue(html.contains("Корзины (групп: 1)"));
        assertTrue(html.contains("Не дошла до заказа"));
        assertTrue(html.contains("Код 3031:"));
        assertTrue(html.contains("корзин без заказа: 1"));
        assertFalse(html.contains("эвристика по этому фрагменту")); // explanatory note removed (AL-23)

        // One copy button per order/cart group (order 111000 + cart 222000), clipboard JS with fallback.
        assertEquals(2, html.split(java.util.regex.Pattern.quote(
                "onclick=\"copyGroupContent(this)\"")).length - 1);
        // Error groups have their own copy buttons too.
        assertTrue(html.contains("onclick=\"copyErrorGroup(this)\""));
        assertTrue(html.contains("aria-label=\"Копировать содержимое группы\""));
        assertTrue(html.contains("navigator.clipboard.writeText"));
        assertTrue(html.contains("execCommand('copy')"));
        assertTrue(html.contains("Скопировано"));

        assertTrue(result.getReportText().contains("НЕ ДОШЛА ДО ЗАКАЗА"));
        assertTrue(result.getReportText().contains("Код 3031:"));
    }
}

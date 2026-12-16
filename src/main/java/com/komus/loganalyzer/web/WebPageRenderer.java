package com.komus.loganalyzer.web;

import com.komus.loganalyzer.config.StandCatalog;
import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.LogEntry;
import com.komus.loganalyzer.model.OrderCartLogEntry;
import com.komus.loganalyzer.service.LogAnalysisResult;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** Renders the single-page UI. Log text is always HTML-escaped; the password is never rendered. */
public final class WebPageRenderer {

    static final int PREVIEW_LIMIT = 200;

    private WebPageRenderer() {
    }

    public static final class FormState {
        public String stand = "";
        public String username = "";
        public String tail = "5000";
        public String date = ""; // yyyy-MM-dd for <input type=date>
        public boolean includeErrors = true;
        public boolean includeOrderCart = true;
        public boolean hasStoredPassword;
    }

    public static String render(StandCatalog catalog, FormState form, LogAnalysisResult result,
                                String username, String error, String info, boolean insecureSsl) {
        StringBuilder h = new StringBuilder(8192);
        h.append("<!DOCTYPE html><html lang=\"ru\"><head><meta charset=\"utf-8\">")
                .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
                .append("<title>Hybris Log Analyzer — локально</title><style>")
                .append("body{font-family:system-ui,Arial,sans-serif;margin:2rem auto;max-width:960px;padding:0 1rem;color:#17202a}")
                .append("label{display:block;margin:.7rem 0 .25rem;font-weight:600}input,select{padding:.5rem;width:100%;box-sizing:border-box}")
                .append(".row{display:grid;grid-template-columns:1fr 1fr;gap:1rem}.check{font-weight:400}button{padding:.6rem 1.2rem;margin:.8rem .5rem .8rem 0;cursor:pointer}")
                .append(".err{background:#fdecea;border:1px solid #c0392b;padding:.8rem;border-radius:6px}.ok{background:#eafaf1;border:1px solid #1e8449;padding:.8rem;border-radius:6px}")
                .append(".warn{background:#fef9e7;border:1px solid #b7950b;padding:.8rem;border-radius:6px}pre{background:#f4f6f7;padding:1rem;overflow:auto;max-height:480px;white-space:pre-wrap;word-break:break-word}")
                .append("</style></head><body>");
        h.append("<h1>Hybris Log Analyzer</h1>");
        h.append("<p>Локальный инструмент: логи забираются из HAC выбранного стенда под вашей учёткой. "
                + "Сервер доступен только на этой машине (127.0.0.1).</p>");
        if (insecureSsl) {
            h.append("<div class=\"warn\"><strong>Внимание: проверка SSL отключена при запуске приложения (--insecure).</strong> "
                    + "Basic-auth credentials могут быть перехвачены при MITM. Не используйте этот режим без необходимости.</div>");
        }
        h.append("<div class=\"warn\">Учётка HAC имеет право выполнять Groovy через "
                + "<code>/hac/console/scripting/execute</code> — фактически команды на стенде. "
                + "Используйте свою учётку и нажимайте «Выйти/Сбросить» после работы. "
                + "Пароль хранится только в памяти сессии (30 минут бездействия) и никуда не записывается.</div>");

        if (error != null) {
            h.append("<div class=\"err\">").append(esc(error)).append("</div>");
        }
        if (info != null) {
            h.append("<div class=\"ok\">").append(esc(info)).append("</div>");
        }

        h.append("<form method=\"post\" action=\"/parse\" id=\"parseForm\">");
        h.append("<label for=\"stand\">Стенд</label><select id=\"stand\" name=\"stand\" required>");
        for (Map.Entry<String, String> e : catalog.asMap().entrySet()) {
            h.append("<option value=\"").append(esc(e.getKey())).append('"');
            if (e.getKey().equals(form.stand)) {
                h.append(" selected");
            }
            h.append('>').append(esc(e.getKey())).append(" — ").append(esc(e.getValue())).append("</option>");
        }
        h.append("</select>");
        h.append("<div class=\"row\"><div><label for=\"username\">Логин HAC</label>")
                .append("<input id=\"username\" name=\"username\" type=\"text\" autocomplete=\"username\" required value=\"")
                .append(esc(form.username)).append("\"></div>");
        h.append("<div><label for=\"password\">Пароль HAC</label>")
                .append("<input id=\"password\" name=\"password\" type=\"password\" autocomplete=\"current-password\"")
                .append(form.hasStoredPassword ? " placeholder=\"сохранён в сессии — можно оставить пустым\"" : "")
                .append("></div></div>");
        h.append("<div class=\"row\"><div><label for=\"tail\">Число строк (tail, 1–50000)</label>")
                .append("<input id=\"tail\" name=\"tail\" type=\"number\" min=\"1\" max=\"50000\" required value=\"")
                .append(esc(form.tail)).append("\"></div>");
        h.append("<div><label for=\"date\">Дата лога</label>")
                .append("<input id=\"date\" name=\"date\" type=\"date\" required value=\"")
                .append(esc(form.date)).append("\"></div></div>");
        h.append("<label class=\"check\"><input type=\"checkbox\" name=\"includeErrors\" value=\"true\"")
                .append(form.includeErrors ? " checked" : "").append("> Фильтр «Ошибки»</label>");
        h.append("<label class=\"check\"><input type=\"checkbox\" name=\"includeOrderCart\" value=\"true\"")
                .append(form.includeOrderCart ? " checked" : "").append("> Фильтр «Заказы и корзины»</label>");
        h.append("<button type=\"submit\" id=\"runBtn\">Забрать и распарсить</button>");
        h.append("</form>");
        h.append("<form method=\"post\" action=\"/logout\"><button type=\"submit\">Выйти/Сбросить сессию</button></form>");
        h.append("<p id=\"loading\" style=\"display:none\">Запрос к HAC выполняется… (таймаут чтения — до 120 с)</p>");
        h.append("<script>document.getElementById('parseForm').addEventListener('submit',function(){")
                .append("document.getElementById('runBtn').disabled=true;document.getElementById('loading').style.display='block';});</script>");

        if (result != null) {
            appendResult(h, result, username);
        }
        h.append("</body></html>");
        return h.toString();
    }

    private static void appendResult(StringBuilder h, LogAnalysisResult r, String username) {
        String when = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(r.getRunAtMillis()));
        h.append("<h2>Результат</h2>");
        h.append("<p>Стенд: <strong>").append(esc(r.getStandCode())).append("</strong> (")
                .append(esc(r.getHacUrl())).append(") | Дата лога: ").append(esc(r.getLogDate()))
                .append(" | tail: ").append(r.getTailLines())
                .append(" | Пользователь: ").append(esc(username == null ? "" : username))
                .append(" | Запуск: ").append(esc(when)).append("</p>");
        h.append("<p><strong>Всего строк:</strong> ").append(r.getTotalLines())
                .append(" &nbsp; <strong>Ошибки:</strong> ").append(r.getErrorOccurrences())
                .append(" (уникальных: ").append(r.getErrorGroups().size()).append(')')
                .append(" &nbsp; <strong>Заказы/корзины:</strong> ").append(r.getOrderCartLogs().size())
                .append(" (уникальных ID: ").append(r.getUniqueOrderCartIdCount()).append(")</p>");
        h.append("<p><a href=\"/download\"><button type=\"button\">Скачать error_logs_*.txt</button></a></p>");

        h.append("<h3>Ошибки (превью)</h3>");
        if (r.getErrorGroups().isEmpty()) {
            h.append("<p>Ошибок не найдено.</p>");
        } else {
            h.append("<pre>");
            int n = Math.min(PREVIEW_LIMIT, r.getErrorGroups().size());
            for (int i = 0; i < n; i++) {
                ErrorGroup g = r.getErrorGroups().get(i);
                LogEntry e = g.getRepresentative();
                if (g.getCount() > 1) {
                    h.append("(x").append(g.getCount()).append(") ");
                }
                h.append(esc(e.getTimestamp())).append(" | ").append(esc(e.getLevel()))
                        .append(" | ").append(esc(e.getLogger())).append(" | ")
                        .append(esc(e.getMessage())).append('\n');
            }
            h.append("</pre>");
            if (r.getErrorGroups().size() > PREVIEW_LIMIT) {
                h.append("<p>Показаны первые ").append(PREVIEW_LIMIT)
                        .append(" групп из ").append(r.getErrorGroups().size())
                        .append(" — полностью в скачанном отчёте.</p>");
            }
        }

        h.append("<h3>Заказы и корзины (превью)</h3>");
        if (r.getOrderCartLogs().isEmpty()) {
            h.append("<p>Записей не найдено.</p>");
        } else {
            h.append("<pre>");
            int n = Math.min(PREVIEW_LIMIT, r.getOrderCartLogs().size());
            for (int i = 0; i < n; i++) {
                OrderCartLogEntry oce = r.getOrderCartLogs().get(i);
                LogEntry e = oce.getEntry();
                h.append('[').append(oce.getKind().name()).append("] ");
                if (!oce.getIds().isEmpty()) {
                    h.append("ID: ").append(esc(oce.getIds().toString())).append(' ');
                }
                h.append(esc(e.getTimestamp())).append(" | ").append(esc(e.getLevel()))
                        .append(" | ").append(esc(e.getLogger())).append(" | ")
                        .append(esc(e.getMessage())).append('\n');
            }
            h.append("</pre>");
            if (r.getOrderCartLogs().size() > PREVIEW_LIMIT) {
                h.append("<p>Показаны первые ").append(PREVIEW_LIMIT)
                        .append(" записей из ").append(r.getOrderCartLogs().size())
                        .append(" — полностью в скачанном отчёте.</p>");
            }
        }
    }

    static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}

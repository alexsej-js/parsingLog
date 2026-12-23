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
        public String tail = "5000";
        public String date = ""; // yyyy-MM-dd for <input type=date>
        public boolean includeErrors = true;
        public boolean includeOrderCart = true;
    }

    private static final String CSS =
            ":root{--bg:#eef1f6;--card:#fff;--ink:#14202e;--muted:#526272;--line:#d5dde6;"
            + "--accent:#0b4fd6;--accent-hover:#0a43b4;--accent-ink:#fff;--error-bg:#fdeceb;--error-line:#b3261e;--error-ink:#7a1a14;"
            + "--ok-bg:#e7f6ec;--ok-line:#137333;--ok-ink:#0d4d22;--warn-bg:#fef7e0;--warn-line:#8a6d00;--warn-ink:#5f4a00;"
            + "--radius:14px;--focus:#f9ab00}"
            + "*{box-sizing:border-box}body{margin:0;font-family:system-ui,-apple-system,'Segoe UI',Roboto,Arial,sans-serif;"
            + "background:var(--bg);color:var(--ink);line-height:1.5}"
            + ".page{max-width:1440px;margin:0 auto;padding:28px 18px 48px}"
            + "header.hero{display:flex;flex-wrap:wrap;align-items:center;gap:12px;margin-bottom:6px}"
            + "h1{font-size:1.7rem;margin:0;letter-spacing:-.02em}.badge{font-size:.78rem;font-weight:700;color:var(--accent);"
            + "border:1.5px solid var(--accent);border-radius:999px;padding:2px 10px;background:#e8effc}"
            + ".card{background:var(--card);border:1px solid var(--line);border-radius:var(--radius);"
            + "box-shadow:0 6px 24px rgba(20,32,46,.07);padding:22px;margin-bottom:18px}"
            + "fieldset{border:0;padding:0;margin:0 0 20px;min-width:0}fieldset:last-of-type{margin-bottom:8px}"
            + "legend{font-size:1.02rem;font-weight:700;padding:0;margin-bottom:10px}"
            + "legend .step{display:inline-flex;align-items:center;justify-content:center;width:24px;height:24px;border-radius:50%;"
            + "background:var(--accent);color:var(--accent-ink);font-size:.85rem;margin-right:8px;vertical-align:2px}"
            + "label{display:block;font-weight:600;margin:12px 0 5px}label:first-of-type{margin-top:0}"
            + ".hint{font-weight:400;font-size:.86rem;color:var(--muted);margin:4px 0 0}"
            + "input[type=text],input[type=password],input[type=number],input[type=date],select{width:100%;padding:11px 12px;"
            + "border:1.5px solid var(--line);border-radius:10px;font:inherit;background:#fff;color:var(--ink)}"
            + "input:hover,select:hover{border-color:#aeb9c6}"
            + ":focus-visible{outline:3px solid var(--focus);outline-offset:2px;border-radius:6px}"
            + "input:focus,select:focus{border-color:var(--accent);outline:3px solid rgba(11,79,214,.25);outline-offset:0}"
            + ".grid{display:grid;grid-template-columns:1fr 1fr;gap:6px 18px}"
            + ".btn{font:inherit;font-weight:700;border-radius:10px;border:1.5px solid transparent;padding:11px 20px;cursor:pointer;"
            + "display:inline-flex;align-items:center;justify-content:center;text-align:center;gap:9px;text-decoration:none;"
            + "min-width:232px;min-height:46px}"
            + ".btn-primary{background:var(--accent);color:var(--accent-ink)}.btn-primary:hover{background:var(--accent-hover)}"
            + ".btn-primary:disabled{background:#8fa8cf;cursor:wait}"
            + ".btn-ghost{background:#fff;color:var(--ink);border-color:var(--line)}.btn-ghost:hover{border-color:#aeb9c6}"
            + ".actions{display:flex;flex-wrap:wrap;gap:10px;align-items:center;margin-top:6px}"
            + ".checks{display:grid;gap:10px;margin-top:4px}"
            + ".check{display:flex;gap:10px;align-items:flex-start;font-weight:600;margin:0;padding:12px 14px;"
            + "border:1.5px solid var(--line);border-radius:10px;cursor:pointer;background:#fbfcfe}"
            + ".check:hover{border-color:#aeb9c6}.check input{width:20px;height:20px;margin:2px 0 0;accent-color:var(--accent);flex:none}"
            + ".check small{display:block;font-weight:400;color:var(--muted)}"
            + ".alert{border-radius:10px;padding:13px 16px;margin:0 0 16px;border:1.5px solid;font-weight:500}"
            + ".err{background:var(--error-bg);border-color:var(--error-line);color:var(--error-ink)}"
            + ".ok{background:var(--ok-bg);border-color:var(--ok-line);color:var(--ok-ink)}"
            + ".warn{background:var(--warn-bg);border-color:var(--warn-line);color:var(--warn-ink);font-weight:400}"
            + ".spinner{width:18px;height:18px;flex:none;border-radius:50%;border:3px solid rgba(255,255,255,.45);"
            + "border-top-color:#fff;animation:spin .8s linear infinite}"
            + "@keyframes spin{to{transform:rotate(360deg)}}"
            + ".loading{color:var(--muted);margin:10px 0 0}"
            + ".stats{display:grid;grid-template-columns:repeat(auto-fit,minmax(140px,1fr));gap:12px;margin:14px 0}"
            + ".stat-critical{border-color:#b3261e;background:#fdeceb}.stat-critical b{color:#b3261e}"
            + ".badge{display:inline-block;padding:1px 9px;border-radius:999px;font-weight:700;font-size:.78rem;vertical-align:2px}"
            + ".badge-critical{background:#b3261e;color:#fff}.badge-high{background:#f9ab00;color:#3a2a00}"
            + ".badge-status-ok{background:#e6f4ea;color:#185c2e}.badge-status-err{background:#b3261e;color:#fff}"
            + ".pim-msg{border:1px solid var(--border);border-left:4px solid var(--border);border-radius:8px;padding:10px 12px;margin:10px 0}"
            + ".pim-msg.err{border-left-color:#b3261e;background:#fdf3f2}"
            + ".pim-msg h3{margin:0 0 6px;font-size:.95rem}table.kv{border-collapse:collapse;margin:6px 0 10px;max-width:100%}"
            + "table.pim-table{border-collapse:collapse;width:100%;min-width:1080px;margin:0}"
            + "table.pim-table th,table.pim-table td{border:1px solid var(--border);padding:6px 8px;text-align:left;vertical-align:top;font-size:.86rem;word-break:break-word}"
            + "table.pim-table thead th{background:var(--accent-soft);position:sticky;top:0;z-index:1}"
            + "table.pim-table tr.pim-err{background:#fdf3f2}table.pim-table td details{min-width:180px}"
            + "details.accordion{margin-top:16px;border:1px solid var(--border);border-radius:10px;padding:10px 14px;background:#fff}"
            + "details.accordion.card{padding:10px 14px}summary.accordion-head{cursor:pointer;font-size:1.08rem;font-weight:700;list-style:none;padding:4px 0 4px 2px}"
            + "summary.accordion-head::-webkit-details-marker{display:none}summary.accordion-head::marker{content:none}"
            + "summary.accordion-head::before{content:\"▸\";display:inline-block;margin-right:8px;color:var(--accent);transition:transform .15s ease}"
            + "details.accordion[open]>summary.accordion-head::before{transform:rotate(90deg)}"
            + "details.accordion[open]>summary.accordion-head{margin-bottom:8px;border-bottom:1px solid var(--border);padding-bottom:8px}"
            + "summary.accordion-head:focus-visible{outline:2px solid var(--accent);outline-offset:2px}"
            + ".oc-group{border:1px solid var(--border);border-radius:8px;padding:8px 10px;margin:8px 0}.oc-head{margin-bottom:4px;display:flex;align-items:center;gap:8px;flex-wrap:wrap}.oc-codes{color:#7a3b00;font-weight:600;margin:2px 0}"
            + ".copy-btn{margin-left:auto;display:inline-flex;align-items:center;gap:6px;border:1px solid var(--border);background:#fff;border-radius:6px;padding:3px 7px;cursor:pointer;color:var(--accent)}"
            + ".egroup{border:1px solid var(--line);border-radius:10px;padding:10px 12px;margin:10px 0;background:#fff}"
            + ".egroup-head{display:flex;gap:8px;align-items:flex-start}"
            + ".egroup-line{font-family:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;font-size:.86rem;white-space:pre-wrap;word-break:break-word}"
            + ".egroup-meta{font-size:.9rem;margin-top:4px;white-space:pre-wrap;word-break:break-word}"
            + "details.egroup-more{margin-top:8px}details.egroup-more>summary{cursor:pointer;color:var(--accent);font-weight:600;font-size:.9rem}"
            + ".copy-btn:hover{background:var(--accent-soft)}.copy-btn .copy-tip{display:none;font-size:.78rem;font-weight:700;color:#185c2e}"
            + ".copy-btn.copied{border-color:#185c2e;color:#185c2e}.copy-btn.copied .copy-tip{display:inline}"
            + ".pim-scroll{overflow:auto;max-height:560px;border:1px solid var(--border);border-radius:8px;margin:10px 0}"
            + "table.pim-table th:nth-child(1),table.pim-table td:nth-child(1){min-width:132px}"
            + "table.pim-table th:nth-child(2),table.pim-table td:nth-child(2){min-width:92px}table.pim-table th:nth-child(3),table.pim-table td:nth-child(3){min-width:92px}"
            + "table.pim-table th:nth-child(4),table.pim-table td:nth-child(4){min-width:220px}table.pim-table th:nth-child(5),table.pim-table td:nth-child(5){min-width:260px}"
            + "table.pim-table th:nth-child(6),table.pim-table td:nth-child(6){min-width:200px}"
            + "table.kv th,table.kv td{border:1px solid var(--border);padding:3px 8px;text-align:left;vertical-align:top;font-size:.85rem;word-break:break-word}"
            + "table.kv th{background:var(--accent-soft);font-weight:600;white-space:nowrap}.corr{background:#fff8e1;border:1px solid #f9ab00;border-radius:8px;padding:8px 12px;margin:10px 0}"
            + ".stat{border:1px solid var(--line);border-radius:12px;padding:14px;background:#fbfcfe}"
            + ".stat b{display:block;font-size:1.45rem;line-height:1.15}.stat span{color:var(--muted);font-size:.86rem}"
            + ".meta{color:var(--muted);margin:0}.meta strong{color:var(--ink)}"
            + "h2{margin:0 0 8px;font-size:1.3rem}h3{margin:20px 0 8px;font-size:1.05rem}"
            + "pre{background:#101c29;color:#e8eef4;border-radius:12px;padding:16px;overflow:auto;max-height:460px;"
            + "white-space:pre-wrap;word-break:break-word;font-size:.86rem;line-height:1.45}"
            + ".empty{color:var(--muted);border:1.5px dashed var(--line);border-radius:10px;padding:16px;text-align:center}"
            + "@media (max-width:720px){.grid,.stats{grid-template-columns:1fr}.page{padding:18px 12px 36px}"
            + ".card{padding:16px}h1{font-size:1.4rem}.btn{width:100%;min-width:0;justify-content:center}}"
            + "@media (prefers-reduced-motion:reduce){.spinner{animation:none}}";

    public static String render(StandCatalog catalog, FormState form, LogAnalysisResult result,
                                String username, String error, String info, boolean insecureSsl) {
        return renderInternal(catalog, form, result, null, error, info, insecureSsl);
    }

    public static String renderOms(StandCatalog catalog, FormState form, LogAnalysisResult result,
                                   com.komus.loganalyzer.kibana.OmsLookup omsLookup,
                                   String error, String info, boolean insecureSsl) {
        return renderInternal(catalog, form, result, omsLookup, error, info, insecureSsl);
    }

    private static String renderInternal(StandCatalog catalog, FormState form, LogAnalysisResult result,
                                com.komus.loganalyzer.kibana.OmsLookup omsLookup,
                                String error, String info, boolean insecureSsl) {
        StringBuilder h = new StringBuilder(12288);
        h.append("<!DOCTYPE html><html lang=\"ru\"><head><meta charset=\"utf-8\">")
                .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
                .append("<title>Hybris Log Analyzer — локально</title><style>")
                .append(CSS)
                .append("</style></head><body><div class=\"page\">");

        h.append("<header class=\"hero\"><h1>Hybris Log Analyzer</h1>")
                .append("<span class=\"badge\">только этот компьютер · 127.0.0.1</span></header>");

        if (insecureSsl) {
            h.append("<div class=\"alert warn\" role=\"alert\"><strong>Внимание: проверка SSL отключена при запуске приложения (--insecure).</strong> "
                    + "Basic-auth credentials могут быть перехвачены при MITM. Не используйте этот режим без необходимости.</div>");
        }

        if (error != null) {
            h.append("<div class=\"alert err\" role=\"alert\">").append(esc(error)).append("</div>");
        }
        if (info != null) {
            h.append("<div class=\"alert ok\" role=\"status\">").append(esc(info)).append("</div>");
        }

        h.append("<section class=\"card\" aria-labelledby=\"formTitle\"><h2 id=\"formTitle\" hidden>Параметры запуска</h2>")
                .append("<form method=\"post\" action=\"/parse\" id=\"parseForm\">");

        // 1. Stand
        h.append("<fieldset><legend><span class=\"step\" aria-hidden=\"true\">1</span>Стенд</legend>")
                .append("<label for=\"stand\">Стенд со стендовым логом</label>")
                .append("<select id=\"stand\" name=\"stand\" required aria-describedby=\"standHint\">");
        for (StandCatalog.Stand stand : catalog.stands()) {
            h.append("<option value=\"").append(esc(stand.getCode())).append('"');
            if (stand.getCode().equals(form.stand)) {
                h.append(" selected");
            }
            h.append('>').append(esc(stand.getDisplayName())).append(" — ").append(esc(stand.getBaseUrl()));
            if (stand.isMultiNode()) {
                h.append(" · нод: ").append(stand.getNodeBaseUrls().size()).append(" (склейка)");
            }
            h.append("</option>");
        }
        h.append("</select><p class=\"hint\" id=\"standHint\">Лог будет запрошен через HAC именно этого стенда. "
                + "Для Stage лог склеивается со всех нод стенда.</p></fieldset>");

        // 3. Parameters
        h.append("<fieldset><legend><span class=\"step\" aria-hidden=\"true\">2</span>Параметры лога</legend>")
                .append("<div class=\"grid\"><div>")
                .append("<label for=\"tail\">Число строк (tail)</label>")
                .append("<input id=\"tail\" name=\"tail\" type=\"number\" min=\"1\" max=\"50000\" step=\"1\" required value=\"")
                .append(esc(form.tail)).append("\" aria-describedby=\"tailHint\">")
                .append("<p class=\"hint\" id=\"tailHint\">От 1 до 50 000. Для первой проверки хватит 500–5 000.</p></div>")
                .append("<div><label for=\"date\">Дата лога</label>")
                .append("<input id=\"date\" name=\"date\" type=\"date\" required value=\"")
                .append(esc(form.date)).append("\" aria-describedby=\"dateHint\">")
                .append("<p class=\"hint\" id=\"dateHint\">Файл console-&lt;дата&gt;.log на стенде.</p></div></div>")
                .append("<div class=\"checks\" role=\"group\" aria-label=\"Что искать в логе\">")
                .append("<label class=\"check\"><input type=\"checkbox\" name=\"includeErrors\" value=\"true\"")
                .append(form.includeErrors ? " checked" : "")
                .append("><span>Ошибки<small>Группировка дублей, свежие сверху</small></span></label>")
                .append("<label class=\"check\"><input type=\"checkbox\" name=\"includeOrderCart\" value=\"true\"")
                .append(form.includeOrderCart ? " checked" : "")
                .append("><span>Заказы и корзины<small>Строки с ID заказов и корзин</small></span></label>")
                .append("</div><p class=\"hint\">Должен быть включён хотя бы один фильтр.</p></fieldset>");

        h.append("<div class=\"actions\">")
                .append("<button type=\"submit\" class=\"btn btn-primary\" id=\"runBtn\">Забрать и распарсить</button>")
                .append("</div>")
                .append("<p class=\"loading\" id=\"loading\" role=\"status\" hidden>Запрос к HAC выполняется… "
                        + "при большом tail это может занять до двух минут, не закрывайте страницу.</p>")
                .append("</form>")
                .append("<form method=\"post\" action=\"/logout\" class=\"actions\">")
                .append("<button type=\"submit\" class=\"btn btn-ghost\">Выйти/Сбросить сессию</button></form>")
                .append("</section>");

        h.append("<script>(function(){"
                + "var f=document.getElementById('parseForm'),b=document.getElementById('runBtn'),l=document.getElementById('loading');"
                + "f.addEventListener('submit',function(){b.disabled=true;b.innerHTML='<span class=\"spinner\" aria-hidden=\"true\"></span>Выполняется…';l.hidden=false;});"
                + "function done(btn){btn.classList.add('copied');setTimeout(function(){btn.classList.remove('copied');},2000);}"
                + "function fallback(text,btn){var ta=document.createElement('textarea');ta.value=text;ta.setAttribute('readonly','');"
                + "ta.style.position='fixed';ta.style.opacity='0';document.body.appendChild(ta);ta.select();"
                + "try{document.execCommand('copy');done(btn);}catch(e){}document.body.removeChild(ta);}"
                + "function copyText(text,btn){if(navigator.clipboard&&navigator.clipboard.writeText){navigator.clipboard.writeText(text).then(function(){done(btn);},function(){fallback(text,btn);});}"
                + "else{fallback(text,btn);}}"
                + "window.copyGroupContent=function(btn){var g=btn.closest('.oc-group');if(!g){return;}"
                + "var head=g.querySelector('.oc-head'),pre=g.querySelector('pre'),text='';"
                + "if(head){text+=head.textContent.replace(/\\s+/g,' ').trim()+'\\n';}"
                + "g.querySelectorAll('.oc-codes').forEach(function(e){text+=e.textContent.trim()+'\\n';});"
                + "if(pre){text+=pre.textContent;}"
                + "copyText(text,btn);};" 
                + "window.copyErrorGroup=function(btn){var g=btn.closest('.egroup');if(!g){return;}"
                + "var badge=g.querySelector('.badge'),cnt=g.querySelector('.egroup-count'),full=g.querySelector('.egroup-full'),text='';"
                + "if(badge){text+=badge.textContent.trim()+' ';}"
                + "if(cnt){text+=cnt.textContent.trim()+' ';}"
                + "if(full){text+=full.textContent.trim();}"
                + "else{var line=g.querySelector('.egroup-line'),meta=g.querySelector('.egroup-meta');"
                + "if(line){text+=line.textContent.trim();}if(meta){text+='\\n'+meta.textContent.trim();}}"
                + "copyText(text,btn);};" 
                + "})();</script>");

        if (result != null) {
            appendResult(h, result, catalog.displayName(result.getStandCode()));
            appendPimSection(h, result);
        }
        appendOmsSection(h, omsLookup);
        h.append("</div></body></html>");
        return h.toString();
    }

    private static void appendOmsSection(StringBuilder h, com.komus.loganalyzer.kibana.OmsLookup lookup) {
        boolean hasHits = lookup != null && !lookup.hasError() && !lookup.getHits().isEmpty();
        h.append("<details class=\"accordion card\"").append(hasHits ? " open" : "")
                .append("><summary class=\"accordion-head\" id=\"omsTitle\">Заказы ОМС ");
        if (lookup == null) {
            h.append("<span class=\"badge\">поиск по номеру</span>");
        } else {
            h.append("<span class=\"badge\">заказ ").append(esc(lookup.getOrderNumber()));
            if (lookup.hasError()) {
                h.append(" · ошибка поиска");
            } else {
                h.append(" · хитов: ").append(lookup.getHits().size());
            }
            h.append("</span>");
        }
        h.append("</summary>");
        h.append("<form method=\"post\" action=\"/oms-search\">")
                .append("<label for=\"omsOrder\">Номер заказа ОМС</label>")
                .append("<div class=\"grid\"><div><input id=\"omsOrder\" name=\"omsOrder\" type=\"text\" inputmode=\"numeric\" ")
                .append("autocomplete=\"off\" placeholder=\"5008174219\" value=\"")
                .append(lookup == null ? "" : esc(lookup.getOrderNumber()))
                .append("\" aria-describedby=\"omsHint\"></div>")
                .append("<div><button type=\"submit\" class=\"btn btn-primary\">Найти в Kibana</button></div></div>")
                .append("<p class=\"hint\" id=\"omsHint\">Поиск в Kibana (индекс imk-integration*) по номеру заказа, ")
                .append("без ограничения по времени: номер уникален. Креды Kibana — из локального config.properties.</p>")
                .append("</form>");
        if (lookup == null) {
            h.append("<p class=\"empty\">Введите номер заказа ОМС и нажмите «Найти в Kibana».</p>");
        } else if (lookup.hasError()) {
            h.append("<p class=\"empty\">").append(esc(lookup.getError())).append("</p>");
        } else if (lookup.getHits().isEmpty()) {
            h.append("<p class=\"empty\">По номеру ").append(esc(lookup.getOrderNumber()))
                    .append(" в Kibana ничего не найдено (индекс imk-integration*).</p>");
        } else {
            h.append("<div class=\"pim-scroll\" tabindex=\"0\" aria-label=\"Таблица заказов ОМС\">")
                    .append("<table class=\"pim-table\"><thead><tr><th scope=\"col\">Время</th>")
                    .append("<th scope=\"col\">Номер</th><th scope=\"col\">Источник</th>")
                    .append("<th scope=\"col\">Сообщение</th></tr></thead><tbody>");
            for (com.komus.loganalyzer.kibana.OmsHit hit : lookup.getHits()) {
                h.append("<tr><td>").append(hit.getTimestamp().isEmpty() ? "—" : esc(hit.getTimestamp())).append("</td>")
                        .append("<td>").append(hit.getSpecificationNumber().isEmpty() ? "—" : esc(hit.getSpecificationNumber())).append("</td>")
                        .append("<td>").append(hit.getSourceSystem().isEmpty() ? "—" : esc(hit.getSourceSystem())).append("</td><td>");
                String message = !hit.getOriginal().isEmpty() ? hit.getOriginal() : hit.getRawSource();
                if (message.length() <= 160) {
                    h.append(esc(message));
                } else {
                    h.append("<details><summary>Показать сообщение</summary><pre tabindex=\"0\">")
                            .append(esc(message)).append("</pre></details>");
                }
                h.append("</td></tr>");
            }
            h.append("</tbody></table></div>");
        }
        h.append("</details>");
    }

    private static void appendPimSection(StringBuilder h, LogAnalysisResult r) {
        String pimBadge;
        if (!r.getPimError().isEmpty()) {
            pimBadge = "не получен";
        } else if (r.hasPimLog()) {
            int pimCount;
            try {
                pimCount = new com.komus.loganalyzer.pim.PimLogParser().parse(r.getPimLogText()).size();
            } catch (RuntimeException e) {
                pimCount = -1;
            }
            pimBadge = pimCount >= 0 ? pimCount + " сообщений" : "получен";
        } else {
            pimBadge = "не запрашивался";
        }
        h.append("<details class=\"accordion card\"><summary class=\"accordion-head\" id=\"pimTitle\">Логи PIM ")
                .append("<span class=\"badge\">").append(esc(pimBadge)).append("</span></summary>");
        if (!r.getPimNodeLabel().isEmpty()) {
            h.append("<p class=\"meta\">PIM взят с ноды: ").append(esc(r.getPimNodeLabel()))
                    .append(" (только первая нода стенда).</p>");
        }
        if (!r.getPimError().isEmpty()) {
            String pimError = r.getPimError();
            if (pimError.contains("outputText is empty")) {
                h.append("<p class=\"empty\">PIM-лог за выбранную дату пуст или файл PIM-лога "
                        + "отсутствует на стенде. Основной результат выше получен как обычно.</p>");
            } else if (pimError.contains("HAC HTTP 401") || pimError.contains("HAC HTTP 403")) {
                h.append("<p class=\"empty\">PIM-лог не получен: HAC отклонил запрос (401/403). "
                        + "Основной результат выше получен как обычно.</p>");
            } else {
                h.append("<p class=\"empty\">Не удалось получить PIM-лог: ")
                        .append(esc(pimError))
                        .append(". Основной результат выше получен как обычно.</p>");
            }
        } else if (r.hasPimLog()) {
            appendStructuredPim(h, r);
        } else {
            h.append("<p class=\"empty\">PIM-лог в этом запуске не запрашивался.</p>");
        }
        h.append("</details>");
    }

    private static void appendOrderCartSection(StringBuilder h,
            java.util.List<com.komus.loganalyzer.model.OrderCartGroup> groups, boolean orders) {
        java.util.List<com.komus.loganalyzer.model.OrderCartGroup> section =
                new java.util.ArrayList<com.komus.loganalyzer.model.OrderCartGroup>();
        for (com.komus.loganalyzer.model.OrderCartGroup g : groups) {
            if (orders ? g.hasOrder() : (!g.hasOrder() && g.hasCart())) {
                section.add(g);
            }
        }
        if (!orders) {
            // Groups with neither order nor cart kind go last, unlabelled as carts.
            for (com.komus.loganalyzer.model.OrderCartGroup g : groups) {
                if (!g.hasOrder() && !g.hasCart()) {
                    section.add(g);
                }
            }
        }
        if (section.isEmpty()) {
            return;
        }
        h.append("<h4>").append(orders ? "Заказы" : "Корзины").append(" (групп: ")
                .append(section.size()).append(")</h4>");
        for (com.komus.loganalyzer.model.OrderCartGroup g : section) {
            h.append("<div class=\"oc-group\"><div class=\"oc-head\"><strong>")
                    .append(g.hasOrder() ? "Заказ " : (g.hasCart() ? "Корзина " : "Запись "))
                    .append(g.getId() == null ? "без ID" : esc(g.getId())).append("</strong> · строк: ")
                    .append(g.getEntries().size());
            if (g.isCartWithoutOrder()) {
                h.append(" <span class=\"badge badge-high\">Не дошла до заказа</span>");
            }
            h.append("<button type=\"button\" class=\"copy-btn\" onclick=\"copyGroupContent(this)\" ")
                    .append("title=\"Копировать содержимое группы\" aria-label=\"Копировать содержимое группы\">")
                    .append("<svg viewBox=\"0 0 24 24\" width=\"14\" height=\"14\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"2\" aria-hidden=\"true\">")
                    .append("<rect x=\"9\" y=\"9\" width=\"12\" height=\"12\" rx=\"2\"/><path d=\"M5 15V5a2 2 0 0 1 2-2h10\"/></svg>")
                    .append("<span class=\"copy-tip\" aria-hidden=\"true\">Скопировано</span></button>");
            h.append("</div>");
            for (com.komus.loganalyzer.reference.ErrorCodeMatch match : g.getCodeMatches()) {
                h.append("<div class=\"oc-codes\">").append(esc(match.format())).append("</div>");
            }
            h.append("<pre tabindex=\"0\" aria-label=\"Строки группы\">");
            for (OrderCartLogEntry oce : g.getEntries()) {
                LogEntry e = oce.getEntry();
                h.append('[').append(oce.getKind().name()).append("] ");
                if (!oce.getIds().isEmpty()) {
                    h.append("ID: ").append(esc(oce.getIds().toString())).append(' ');
                }
                h.append(esc(e.getTimestamp())).append(" | ").append(esc(e.getLevel()))
                        .append(" | ").append(esc(e.getLogger())).append(" | ")
                        .append(esc(e.getMessage())).append('\n');
            }
            h.append("</pre></div>");
        }
    }

    private static void appendStructuredPim(StringBuilder h, LogAnalysisResult r) {
        java.util.List<com.komus.loganalyzer.pim.PimMessage> messages;
        java.util.List<com.komus.loganalyzer.pim.PimErrorCorrelator.Correlation> correlations;
        try {
            messages = new com.komus.loganalyzer.pim.PimLogParser().parse(r.getPimLogText());
            correlations = com.komus.loganalyzer.pim.PimErrorCorrelator.correlate(
                    r.getErrorGroups(), messages);
        } catch (RuntimeException e) {
            h.append("<p class=\"meta\">Не удалось структурировать PIM-лог, показан исходный текст:</p>")
                    .append("<pre tabindex=\"0\" aria-label=\"Логи PIM\">")
                    .append(esc(r.getPimLogText())).append("</pre>");
            return;
        }
        java.util.Map<Integer, java.util.List<com.komus.loganalyzer.pim.PimErrorCorrelator.Correlation>> byPim =
                new java.util.HashMap<Integer, java.util.List<com.komus.loganalyzer.pim.PimErrorCorrelator.Correlation>>();
        for (com.komus.loganalyzer.pim.PimErrorCorrelator.Correlation c : correlations) {
            java.util.List<com.komus.loganalyzer.pim.PimErrorCorrelator.Correlation> list =
                    byPim.get(Integer.valueOf(c.getPimIndex()));
            if (list == null) {
                list = new java.util.ArrayList<com.komus.loganalyzer.pim.PimErrorCorrelator.Correlation>();
                byPim.put(Integer.valueOf(c.getPimIndex()), list);
            }
            list.add(c);
        }
        // Newest first; messages without a parseable time go last, original order kept inside ties.
        java.util.List<com.komus.loganalyzer.pim.PimMessage> sorted =
                new java.util.ArrayList<com.komus.loganalyzer.pim.PimMessage>(messages);
        sorted.sort(new java.util.Comparator<com.komus.loganalyzer.pim.PimMessage>() {
            @Override public int compare(com.komus.loganalyzer.pim.PimMessage a,
                                         com.komus.loganalyzer.pim.PimMessage b) {
                java.time.LocalDateTime ta = pimTime(a.getTimestamp());
                java.time.LocalDateTime tb = pimTime(b.getTimestamp());
                if (ta == null && tb == null) { return 0; }
                if (ta == null) { return 1; }
                if (tb == null) { return -1; }
                return tb.compareTo(ta);
            }
        });
        h.append("<div class=\"pim-scroll\" tabindex=\"0\" aria-label=\"Таблица сообщений PIM\">")
                .append("<table class=\"pim-table\"><caption class=\"hint\">Сообщения PIM: одна строка — одно сообщение</caption><thead><tr>")
                .append("<th scope=\"col\">Время</th><th scope=\"col\">Статус</th>")
                .append("<th scope=\"col\">Метод</th><th scope=\"col\">Интерфейс</th>")
                .append("<th scope=\"col\">Ошибка/исключение из основного лога</th>")
                .append("<th scope=\"col\">Детали</th></tr></thead><tbody>");
        int shown = 0;
        for (com.komus.loganalyzer.pim.PimMessage m : sorted) {
            if (++shown > 100) {
                h.append("<tr><td colspan=\"6\">Показаны первые 100 свежих сообщений; остальные — в исходном тексте ниже.</td></tr>");
                break;
            }
            appendPimRow(h, m, byPim.get(Integer.valueOf(m.getIndex())));
        }
        h.append("</tbody></table></div>");
        h.append("<details><summary>Показать исходный PIM-лог целиком</summary>")
                .append("<pre tabindex=\"0\" aria-label=\"Исходный лог PIM\">")
                .append(esc(r.getPimLogText())).append("</pre></details>");
    }

    private static java.time.LocalDateTime pimTime(String text) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        String t = text.trim().replace('/', '-').replace('T', ' ').replaceAll("Z$", "");
        String[] patterns = {"yyyy-MM-dd HH:mm:ss.SSS", "yyyy-MM-dd HH:mm:ss"};
        for (String pattern : patterns) {
            try {
                return java.time.LocalDateTime.parse(t,
                        java.time.format.DateTimeFormatter.ofPattern(pattern));
            } catch (RuntimeException ignored) {
                // try next pattern
            }
        }
        return null;
    }

    private static void appendPimRow(StringBuilder h, com.komus.loganalyzer.pim.PimMessage m,
            java.util.List<com.komus.loganalyzer.pim.PimErrorCorrelator.Correlation> links) {
        h.append("<tr").append(m.isErrorStatus() ? " class=\"pim-err\"" : "").append(">");
        h.append("<td>").append(m.getTimestamp().isEmpty() ? "—" : esc(m.getTimestamp()))
                .append("<br><span class=\"hint\">#").append(m.getIndex()).append("</span></td>");
        h.append("<td>");
        if (m.getStatusCode() != null) {
            h.append("<span class=\"badge ").append(m.isErrorStatus() ? "badge-status-err" : "badge-status-ok")
                    .append("\">HTTP ").append(m.getStatusCode()).append("</span>");
        } else {
            h.append("—");
        }
        h.append("</td>");
        String method = m.getMethod();
        if (!m.getDirection().isEmpty()) {
            method = method.isEmpty() ? m.getDirection() : method + " · " + m.getDirection();
        }
        h.append("<td>").append(method.isEmpty() ? "—" : esc(method)).append("</td>");
        h.append("<td>").append(m.getInterfaceNumber().isEmpty() ? "—" : esc(m.getInterfaceNumber())).append("</td>");
        h.append("<td>");
        if (links == null || links.isEmpty()) {
            h.append("—");
        } else {
            com.komus.loganalyzer.pim.PimErrorCorrelator.Correlation first = links.get(0);
            h.append("<span class=\"badge badge-high\">есть в основном логе</span> ")
                    .append(esc(first.getGroupSummary()));
            if (links.size() > 1) {
                h.append(" <span class=\"hint\">(ещё ").append(links.size() - 1).append(")</span>");
            }
            h.append("<br><span class=\"hint\">").append(esc(String.join("; ", first.getReasons()))).append("</span>");
        }
        h.append("</td>");
        h.append("<td><details><summary>Детали</summary>");
        if (!m.getHeaders().isEmpty()) {
            h.append("<table class=\"kv\" aria-label=\"Заголовки\"><caption>Заголовки</caption>");
            for (java.util.Map.Entry<String, String> e : m.getHeaders().entrySet()) {
                h.append("<tr><th scope=\"row\">").append(esc(e.getKey())).append("</th><td>")
                        .append(esc(e.getValue())).append("</td></tr>");
            }
            h.append("</table>");
        }
        for (com.komus.loganalyzer.pim.PimMessage.JsonBlock block : m.getJsonBlocks()) {
            h.append("<p class=\"meta\"><strong>").append(esc(block.getLabel())).append("</strong></p>");
            if (block.isObject() && !block.getTopLevelPairs().isEmpty()) {
                h.append("<table class=\"kv\">");
                for (String[] pair : block.getTopLevelPairs()) {
                    h.append("<tr><th scope=\"row\">").append(esc(pair[0])).append("</th><td>")
                            .append(esc(pair[1])).append("</td></tr>");
                }
                h.append("</table>");
            }
            h.append("<details><summary>JSON целиком</summary><pre tabindex=\"0\">")
                    .append(esc(block.getPretty())).append("</pre></details>");
        }
        if (!m.hasStructure()) {
            h.append("<pre tabindex=\"0\">").append(esc(m.getRawText())).append("</pre>");
        }
        if (links != null) {
            for (com.komus.loganalyzer.pim.PimErrorCorrelator.Correlation c : links) {
                h.append("<p class=\"meta\">↔ Основной лог: «").append(esc(c.getGroupSummary()))
                        .append("» (").append(esc(String.join("; ", c.getReasons()))).append(")</p>");
            }
        }
        h.append("</details></td></tr>");
    }

    private static void appendErrorGroup(StringBuilder h, ErrorGroup g) {
        LogEntry e = g.getRepresentative();
        h.append("<div class=\"egroup\"><div class=\"egroup-head\">");
        if (g.getCriticality() == com.komus.loganalyzer.model.Criticality.CRITICAL) {
            h.append("<span class=\"badge badge-critical\">КРИТИЧНО</span> ");
        } else if (g.getCriticality() == com.komus.loganalyzer.model.Criticality.HIGH) {
            h.append("<span class=\"badge badge-high\">ВАЖНО</span> ");
        }
        if (g.getCount() > 1) {
            h.append("<span class=\"egroup-count\">(x").append(g.getCount()).append(")</span> ");
        }
        h.append("<span class=\"egroup-line\">").append(esc(e.getTimestamp())).append(" | ")
                .append(esc(e.getLevel())).append(" | ").append(esc(e.getLogger())).append(" | ")
                .append(esc(e.getMessage())).append("</span>");
        h.append("<button type=\"button\" class=\"copy-btn\" onclick=\"copyErrorGroup(this)\" ")
                .append("title=\"Копировать группу ошибок\" aria-label=\"Копировать группу ошибок\">")
                .append("<svg viewBox=\"0 0 24 24\" width=\"14\" height=\"14\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"2\" aria-hidden=\"true\">")
                .append("<rect x=\"9\" y=\"9\" width=\"12\" height=\"12\" rx=\"2\"/><path d=\"M5 15V5a2 2 0 0 1 2-2h10\"/></svg>")
                .append("<span class=\"copy-tip\" aria-hidden=\"true\">Скопировано</span></button>");
        h.append("</div>");
        StringBuilder meta = new StringBuilder();
        if (!g.getExplanation().isEmpty()) {
            meta.append("Что произошло: ").append(esc(g.getExplanation())).append('\n');
        }
        for (com.komus.loganalyzer.reference.ErrorCodeMatch match : g.getCodeMatches()) {
            meta.append(esc(match.format())).append('\n');
        }
        if (!g.getRootCause().isEmpty()) {
            meta.append("Первопричина: ").append(esc(g.getRootCause())).append('\n');
        }
        if (meta.length() > 0) {
            h.append("<div class=\"egroup-meta\">").append(meta.toString().trim()).append("</div>");
        }
        if (g.hasMoreDetail()) {
            h.append("<details class=\"egroup-more\"><summary>Показать полностью</summary>")
                    .append("<pre class=\"egroup-full\" tabindex=\"0\">");
            h.append(esc(e.getTimestamp())).append(" | ").append(esc(e.getLevel()))
                    .append(" | ").append(esc(e.getLogger())).append(" | ")
                    .append(esc(e.getMessage())).append('\n');
            if (!g.getFullExplanation().isEmpty()) {
                h.append("Что произошло: ").append(esc(g.getFullExplanation())).append('\n');
            }
            for (com.komus.loganalyzer.reference.ErrorCodeMatch match : g.getCodeMatches()) {
                h.append(esc(match.format())).append('\n');
            }
            if (!g.getRootCause().isEmpty()) {
                h.append("Первопричина: ").append(esc(g.getRootCause())).append('\n');
            }
            if (!g.getContextLines().isEmpty()) {
                h.append("Первое вхождение, все строки (").append(g.getContextLines().size())
                        .append("):\n");
                for (String line : g.getContextLines()) {
                    h.append(esc(line)).append('\n');
                }
            }
            h.append("</pre></details>");
        }
        h.append("</div>");
    }

    private static void appendResult(StringBuilder h, LogAnalysisResult r, String standDisplayName) {
        String when = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(r.getRunAtMillis()));
        String standName = standDisplayName == null || standDisplayName.isEmpty()
                ? r.getStandCode() : standDisplayName;
        h.append("<section class=\"card\" aria-labelledby=\"resultTitle\"><h2 id=\"resultTitle\">Результат</h2>");
        h.append("<p class=\"meta\">Стенд: <strong>").append(esc(standName)).append("</strong> (")
                .append(esc(r.getHacUrl())).append(") · Дата лога: <strong>").append(esc(r.getLogDate()))
                .append("</strong> · tail: <strong>").append(r.getTailLines())
                .append("</strong> · Запуск: <strong>").append(esc(when)).append("</strong></p>");
        if (r.isMultiNode()) {
            h.append("<p class=\"meta\">Ноды стенда: ");
            boolean first = true;
            for (LogAnalysisResult.NodeInfo node : r.getNodeResults()) {
                if (!first) {
                    h.append(" · ");
                }
                first = false;
                h.append(esc(node.getLabel())).append(" — ");
                if (node.isOk()) {
                    h.append("получено строк: ").append(node.getLines());
                } else {
                    h.append("<strong>недоступна</strong> (").append(esc(node.getError())).append(')');
                }
            }
            h.append("</p>");
        }

        int criticalGroups = 0;
        for (ErrorGroup g : r.getErrorGroups()) {
            if (g.getCriticality() == com.komus.loganalyzer.model.Criticality.CRITICAL) {
                criticalGroups++;
            }
        }
        h.append("<div class=\"stats\">")
                .append("<div class=\"stat stat-critical\"><b>").append(criticalGroups)
                .append("</b><span>Критичных групп ошибок</span></div>")
                .append("<div class=\"stat\"><b>").append(r.getTotalLines()).append("</b><span>Всего строк лога</span></div>")
                .append("<div class=\"stat\"><b>").append(r.getErrorOccurrences()).append("</b><span>Ошибок (вхождений)</span></div>")
                .append("<div class=\"stat\"><b>").append(r.getErrorGroups().size()).append("</b><span>Уникальных ошибок</span></div>")
                .append("<div class=\"stat\"><b>").append(r.getOrderCartLogs().size())
                .append("</b><span>Заказы/корзины (строк), уникальных ID: ")
                .append(r.getUniqueOrderCartIdCount()).append("</span></div>")
                .append("</div>");
        // Plain-language counters line kept for readability and existing consumers.
        h.append("<p class=\"meta\">Всего строк: ").append(r.getTotalLines())
                .append(" · Ошибки: ").append(r.getErrorOccurrences())
                .append(" (уникальных: ").append(r.getErrorGroups().size()).append(')')
                .append(" · Заказы/корзины: ").append(r.getOrderCartLogs().size())
                .append(" (уникальных ID: ").append(r.getUniqueOrderCartIdCount()).append(")</p>");
        h.append("<div class=\"actions\"><a class=\"btn btn-primary\" href=\"/download\">Скачать error_logs_*.txt</a>");
        if (r.hasRawLog()) {
            h.append("<a class=\"btn btn-ghost\" href=\"/download-raw\">Скачать исходный лог (.log)</a>");
        }
        h.append("</div>");

        h.append("<details class=\"accordion\" open><summary class=\"accordion-head\">Ошибки ")
                .append("<span class=\"badge\">").append(r.getErrorGroups().size()).append(" групп · ")
                .append(r.getErrorOccurrences()).append(" вхождений</span></summary>");
        if (r.getErrorGroups().isEmpty()) {
            h.append("<p class=\"empty\">Ошибок не найдено.</p>");
        } else {
            int n = Math.min(PREVIEW_LIMIT, r.getErrorGroups().size());
            for (int i = 0; i < n; i++) {
                appendErrorGroup(h, r.getErrorGroups().get(i));
            }
            if (r.getErrorGroups().size() > PREVIEW_LIMIT) {
                h.append("<p class=\"hint\">Показаны первые ").append(PREVIEW_LIMIT)
                        .append(" групп из ").append(r.getErrorGroups().size())
                        .append(" — полностью в скачанном отчёте.</p>");
            }
        }

        h.append("</details>");
        java.util.List<com.komus.loganalyzer.model.OrderCartGroup> ocGroups =
                com.komus.loganalyzer.model.OrderCartGroup.group(r.getOrderCartLogs());
        int orderGroups = 0;
        int cartGroups = 0;
        int cartsWithoutOrder = 0;
        for (com.komus.loganalyzer.model.OrderCartGroup g : ocGroups) {
            if (g.hasOrder()) {
                orderGroups++;
            } else if (g.hasCart()) {
                cartGroups++;
            }
            if (g.isCartWithoutOrder()) {
                cartsWithoutOrder++;
            }
        }
        h.append("<details class=\"accordion\"><summary class=\"accordion-head\">Заказы и корзины Элиты ")
                .append("<span class=\"badge\">").append(r.getOrderCartLogs().size()).append(" записей · групп заказов: ")
                .append(orderGroups).append(" · групп корзин: ").append(cartGroups)
                .append(" · корзин без заказа: ").append(cartsWithoutOrder)
                .append(" · уникальных ID: ").append(r.getUniqueOrderCartIdCount()).append("</span></summary>");
        if (r.getOrderCartLogs().isEmpty()) {
            h.append("<p class=\"empty\">Записей не найдено.</p>");
        } else {
            appendOrderCartSection(h, ocGroups, true);
            appendOrderCartSection(h, ocGroups, false);
        }
        h.append("</details>");
        h.append("</section>");
    }

    static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}

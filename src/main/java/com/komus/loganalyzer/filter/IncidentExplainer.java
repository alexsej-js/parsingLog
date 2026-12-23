package com.komus.loganalyzer.filter;

import com.komus.loganalyzer.model.LogIncident;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns an incident into one short Russian sentence: what happened and why
 * (root cause = last {@code Caused by}). Known exception families get a tailored
 * text; everything else falls back to exception type + shortened message.
 * Long IDs and IPs are masked in the explanation.
 */
public final class IncidentExplainer {

    private static final Pattern MESSAGE_CODE = Pattern.compile(
            "No message found under code '([^']+)' for locale '([^']+)'");
    private static final Pattern RECORDS_COUNT = Pattern.compile("'(\\d+)' records");
    private static final Pattern LONG_ID = Pattern.compile("\\b\\d{6,}\\b");
    private static final Pattern IPV4 = Pattern.compile("\\b\\d{1,3}(\\.\\d{1,3}){3}\\b");
    private static final Pattern EXCEPTION_CLASS = Pattern.compile(
            "([a-zA-Z_$][\\w.$]*(?:Exception|Error|Throwable))");

    private IncidentExplainer() {
    }

    public static String explain(LogIncident incident) {
        return explain(incident, 170);
    }

    /** Same explanation without the 170-char fallback shortening (masking kept). */
    public static String explainFull(LogIncident incident) {
        return explain(incident, Integer.MAX_VALUE);
    }

    private static String explain(LogIncident incident, int detailLimit) {
        if (incident == null || incident.getHead() == null) {
            return "";
        }
        String head = incident.getHead().getMessage();
        String joined = join(head, incident);
        Matcher code = MESSAGE_CODE.matcher(joined);
        boolean hasCode = code.find();

        if (joined.contains("NoSuchMessageException") || hasCode) {
            if (!hasCode) {
                return "Не найден текст сообщения для одной из локалей — в bundle сообщений "
                        + "стенда не хватает перевода, операция падает на поиске текста.";
            }
            String codeValue = code.group(1);
            String locale = code.group(2);
            String what = joined.contains("index") || joined.contains("Index")
                    ? "из-за этого падает индексация элемента в Solr"
                    : "из-за этого падает операция, которой нужен этот текст";
            return mask("Не найден текст сообщения по коду '" + codeValue + "' для локали '" + locale
                    + "' — " + what + ". Скорее всего, в bundle сообщений стенда нет перевода с этим кодом.");
        }
        if (joined.contains("RetryableMessageProcessingException")) {
            Matcher records = RECORDS_COUNT.matcher(joined);
            String count = records.find() ? records.group(1) : "несколько";
            return mask("Не обработано сообщение из очереди: " + count
                    + " записей не прошли обработку, сообщение уйдёт на повторную попытку (retry). "
                    + "Если повторяется — записи застрянут в очереди.");
        }
        if (joined.contains("IndexerException") || joined.contains("failed to process index items")) {
            return "Ошибка индексации Solr: не удалось проиндексировать элемент — не разрешились "
                    + "значения его полей (подробности — в первопричине ниже).";
        }
        if (joined.contains("Error during indexer call")) {
            return "Ошибка вызова индексатора Solr при обновлении индекса — индекс мог остаться "
                    + "необновлённым, проверьте связанную ошибку индексации рядом по времени.";
        }
        if (head.contains("cannot be performed yet")) {
            return "Cronjob не может выполниться сейчас: задача ещё занята предыдущим запуском "
                    + "или не готова. Обычно проходит само при следующем запуске по расписанию.";
        }
        if (head.contains("Error decrypting property 'encodedPassword'")) {
            return "Не удалось расшифровать свойство encodedPassword у элемента: значение, "
                    + "вероятно, хранится не зашифрованным, поэтому использовано как есть. "
                    + "Обычно не ломает работу, но говорит о данных в неожиданном формате.";
        }
        if (head.contains("Could not find editor:")) {
            return mask("Бэк-офис не нашёл редактор для типа " + tailAfter(head, "Could not find editor:")
                    + " — элемент нельзя будет открыть на редактирование в этом редакторе.");
        }
        if (joined.contains("Unable to receive the order because the approval process was not found")
                || joined.contains("No attachment of type B2BApprovalProcessModel")) {
            return "Заказ не принят: не найден процесс согласования (approval process) для действия "
                    + "workflow. Заказ нужно проверить вручную — автоматически он дальше не пойдёт.";
        }
        return fallback(incident, joined, detailLimit);
    }

    private static String fallback(LogIncident incident, String joined, int detailLimit) {
        String source = !incident.getRootCause().isEmpty() ? incident.getRootCause() : joined;
        Matcher m = EXCEPTION_CLASS.matcher(source);
        if (m.find()) {
            String fqcn = m.group(1);
            String simple = fqcn.substring(fqcn.lastIndexOf('.') + 1);
            String detail = source.substring(Math.min(source.length(), m.end())).trim();
            if (detail.startsWith(":")) {
                detail = detail.substring(1).trim();
            }
            return mask("Исключение " + simple + (detail.isEmpty() ? "" : ": " + shorten(detail, detailLimit)));
        }
        String logger = incident.getHead().getLogger();
        return mask("Ошибка" + (logger.isEmpty() ? "" : " в " + logger) + ": "
                + shorten(incident.getHead().getMessage(), detailLimit));
    }

    private static String join(String head, LogIncident incident) {
        StringBuilder sb = new StringBuilder(head);
        for (String line : incident.getContextLines()) {
            sb.append(' ').append(line);
        }
        if (!incident.getRootCause().isEmpty()) {
            sb.append(' ').append(incident.getRootCause());
        }
        return sb.toString();
    }

    private static String tailAfter(String text, String marker) {
        int idx = text.indexOf(marker);
        return idx < 0 ? "" : text.substring(idx + marker.length()).trim();
    }

    private static String shorten(String text, int max) {
        String t = text.trim();
        return t.length() <= max ? t : t.substring(0, max) + "…";
    }

    static String mask(String text) {
        String masked = IPV4.matcher(text).replaceAll("<IP>");
        return LONG_ID.matcher(masked).replaceAll("<ID>");
    }
}

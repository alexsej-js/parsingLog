package com.komus.loganalyzer.pim;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits raw PIM log text into messages and extracts, tolerantly: HTTP status,
 * headers and JSON bodies (request/response). The real PIM file format varies,
 * so every extraction is best-effort and the raw message text is always kept.
 * Never throws: on any failure the whole text becomes one raw message.
 */
public final class PimLogParser {

    private static final Pattern ENTRY_START = Pattern.compile(
            "^(?:INFO|WARN|ERROR|DEBUG|TRACE|FATAL)?\\s*\\|?\\s*(?:jvm\\s+\\S+\\s*\\|\\s*\\S+\\s*\\|\\s*)?"
                    + "\\d{4}[-/]\\d{2}[-/]\\d{2}[ T]\\d{2}:\\d{2}:\\d{2}.*$"
                    + "|^(?:TRACE|DEBUG|INFO|WARN|ERROR|FATAL)[\\s\\[].*$"
                    + "|^\\d{4}[-/]\\d{2}[-/]\\d{2}[ T]\\d{2}:\\d{2}:\\d{2}.*$"
                    + "|^\\{\\s*\"@timestamp\".*$");
    private static final Pattern TIMESTAMP = Pattern.compile(
            "\\d{4}[-/]\\d{2}[-/]\\d{2}[ T]\\d{2}:\\d{2}:\\d{2}(?:\\.\\d+)?");
    private static final Pattern[] STATUS_PATTERNS = {
            Pattern.compile("(?i)\"?(?:http)?status_?code\"?\\s*[:=]\\s*\"?(\\d{3})\"?"),
            Pattern.compile("(?i)status(?:\\s*code)?\\s*[:=]\\s*(\\d{3})"),
            Pattern.compile("HTTP/\\d(?:\\.\\d)?\\s+(\\d{3})\\b"),
            Pattern.compile("(?i)(?:response|ответ)[^\\d\\n]{0,30}?(\\d{3})\\b"),
    };
    private static final Pattern HEADER_LINE = Pattern.compile("^([A-Za-z][A-Za-z0-9-]{1,40}):\\s+(\\S.*)$");
    private static final Pattern EXCEPTION = Pattern.compile("([A-Za-z_$][\\w.$]*?(?:Exception|Error))\\b");
    private static final Pattern METHOD_JSON = Pattern.compile("\"httpMethod\"\\s*:\\s*\"([A-Za-z]+)\"");
    private static final Pattern DIRECTION_JSON = Pattern.compile("\"direction\"\\s*:\\s*\"([A-Za-z]+)\"");
    private static final Pattern METHOD_TEXT = Pattern.compile("\\b(GET|POST|PUT|PATCH|DELETE)\\b");
    private static final Pattern INTERFACE_KEY_JSON = Pattern.compile(
            "(?i)\"interface[\\w.-]*\"\\s*:\\s*\"?(\\d{1,12})\"?");
    private static final Pattern INTERFACE_TEXT = Pattern.compile(
            "(?i)\\binterface\\s*(?:№|#|no\\.?|number|id)?\\s*[:=]?\\s*(\\d{1,10})\\b");
    private static final Pattern INTERFACE_LEADING = Pattern.compile(
            "(?i)\\b(\\d{1,6})\\s+interface\\s+request\\b");
    private static final Pattern DIGITS = Pattern.compile("(\\d{1,12})");
    private static final Set<String> KNOWN_HEADERS = new LinkedHashSet<String>();

    static {
        String[] known = {"content-type", "content-length", "authorization", "cookie", "set-cookie",
                "accept", "accept-encoding", "user-agent", "host", "x-request-id", "x-correlation-id",
                "traceparent", "date", "server", "location", "cache-control"};
        for (String k : known) {
            KNOWN_HEADERS.add(k);
        }
    }

    public List<PimMessage> parse(String pimText) {
        try {
            return parseInternal(pimText == null ? "" : pimText);
        } catch (RuntimeException e) {
            List<PimMessage> fallback = new ArrayList<PimMessage>();
            fallback.add(PimMessage.rawOnly(1, pimText == null ? "" : pimText));
            return fallback;
        }
    }

    private List<PimMessage> parseInternal(String text) {
        List<String> chunks = splitMessages(text);
        List<PimMessage> out = new ArrayList<PimMessage>();
        int index = 1;
        for (String chunk : chunks) {
            if (chunk.trim().isEmpty()) {
                continue;
            }
            out.add(buildMessage(index++, chunk));
        }
        if (out.isEmpty() && !text.trim().isEmpty()) {
            out.add(PimMessage.rawOnly(1, text));
        }
        return out;
    }

    static List<String> splitMessages(String text) {
        List<String> chunks = new ArrayList<String>();
        StringBuilder current = null;
        for (String line : text.split("\n", -1)) {
            if (ENTRY_START.matcher(line.trim()).matches() && current != null
                    && current.toString().trim().length() > 0) {
                chunks.add(current.toString());
                current = new StringBuilder();
            }
            if (current == null) {
                current = new StringBuilder();
            }
            if (current.length() > 0) {
                current.append('\n');
            }
            current.append(line);
        }
        if (current != null && current.toString().trim().length() > 0) {
            chunks.add(current.toString());
        }
        return chunks;
    }

    private PimMessage buildMessage(int index, String chunk) {
        String timestamp = "";
        Matcher ts = TIMESTAMP.matcher(chunk);
        if (ts.find()) {
            timestamp = ts.group();
        }
        Integer status = null;
        for (Pattern p : STATUS_PATTERNS) {
            Matcher m = p.matcher(chunk);
            if (m.find()) {
                try {
                    int v = Integer.parseInt(m.group(1));
                    if (v >= 100 && v <= 599) {
                        status = Integer.valueOf(v);
                        break;
                    }
                } catch (NumberFormatException ignored) {
                    // keep looking
                }
            }
        }
        Map<String, String> headers = extractHeaders(chunk);
        headers.putAll(extractJsonHeaders(chunk));
        List<PimMessage.JsonBlock> blocks = extractKeyedJsonBlocks(chunk);
        if (blocks.isEmpty()) {
            for (JsonSupport.Found found : JsonSupport.findJsonBlocks(chunk, 4)) {
                String label = labelFor(chunk, found.start);
                blocks.add(new PimMessage.JsonBlock(label, JsonSupport.pretty(found.text),
                        JsonSupport.topLevelPairs(found.text)));
            }
        }
        Set<String> exceptions = new LinkedHashSet<String>();
        Matcher em = EXCEPTION.matcher(chunk);
        while (em.find()) {
            String fq = em.group(1);
            int dot = fq.lastIndexOf('.');
            exceptions.add(dot >= 0 ? fq.substring(dot + 1) : fq);
        }
        String method = "";
        Matcher mm = METHOD_JSON.matcher(chunk);
        if (mm.find()) {
            method = mm.group(1).toUpperCase(Locale.ROOT);
        } else {
            Matcher tm = METHOD_TEXT.matcher(chunk);
            if (tm.find()) {
                method = tm.group(1);
            }
        }
        String direction = "";
        Matcher dm = DIRECTION_JSON.matcher(chunk);
        if (dm.find()) {
            direction = dm.group(1).toUpperCase(Locale.ROOT);
        }
        return new PimMessage(index, timestamp, status, headers, blocks, chunk, exceptions,
                extractErrorTexts(chunk)).withMethodDirection(method, direction)
                .withInterfaceNumber(extractInterfaceNumber(chunk, headers));
    }

    /**
     * Interface number only from explicit sources: a JSON key starting with
     * "interface" with a numeric value anywhere in the message, a header whose
     * name mentions interface, or raw text like "interface № 12",
     * "interfaceId=12" or "12 interface request". Arbitrary numbers (product
     * codes etc.) are never treated as an interface number.
     */
    static String extractInterfaceNumber(String chunk, Map<String, String> headers) {
        Matcher jm = INTERFACE_KEY_JSON.matcher(chunk);
        if (jm.find()) {
            return jm.group(1);
        }
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey().toLowerCase(Locale.ROOT).contains("interface")) {
                    Matcher dm = DIGITS.matcher(e.getValue() == null ? "" : e.getValue());
                    if (dm.find()) {
                        return dm.group(1);
                    }
                }
            }
        }
        Matcher tm = INTERFACE_TEXT.matcher(chunk);
        if (tm.find()) {
            return tm.group(1);
        }
        Matcher lm = INTERFACE_LEADING.matcher(chunk);
        return lm.find() ? lm.group(1) : "";
    }

    /** "request" / "odataResponse" (or "response") JSON values as labelled blocks (ECS-style PIM). */
    private static List<PimMessage.JsonBlock> extractKeyedJsonBlocks(String chunk) {
        List<PimMessage.JsonBlock> blocks = new ArrayList<PimMessage.JsonBlock>();
        String request = keyedJsonValue(chunk, "request");
        if (request != null) {
            blocks.add(new PimMessage.JsonBlock("Тело запроса", JsonSupport.pretty(request),
                    JsonSupport.topLevelPairs(request)));
        }
        String response = keyedJsonValue(chunk, "odataResponse");
        if (response == null) {
            response = keyedJsonValue(chunk, "response");
        }
        if (response != null) {
            blocks.add(new PimMessage.JsonBlock("Тело ответа", JsonSupport.pretty(response),
                    JsonSupport.topLevelPairs(response)));
        }
        return blocks;
    }

    private static String keyedJsonValue(String chunk, String key) {
        Matcher km = Pattern.compile("\"" + key + "\"\\s*:").matcher(chunk);
        if (!km.find()) {
            return null;
        }
        int i = km.end();
        while (i < chunk.length() && Character.isWhitespace(chunk.charAt(i))) {
            i++;
        }
        if (i >= chunk.length() || (chunk.charAt(i) != '{' && chunk.charAt(i) != '[')) {
            return null;
        }
        List<JsonSupport.Found> found = JsonSupport.findJsonBlocks(chunk.substring(i), 1);
        return found.isEmpty() ? null : found.get(0).text;
    }

    /** "headers":{...} JSON object as a header map (secrets masked). */
    private static Map<String, String> extractJsonHeaders(String chunk) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        String headersJson = keyedJsonValue(chunk, "headers");
        if (headersJson == null) {
            return out;
        }
        for (String[] pair : JsonSupport.topLevelPairs(headersJson)) {
            String keyLower = pair[0].toLowerCase(Locale.ROOT);
            String value = pair[1];
            if (keyLower.contains("token") || keyLower.equals("authorization")
                    || keyLower.contains("cookie") || keyLower.contains("secret")) {
                value = "***";
            }
            out.put(pair[0], value);
        }
        return out;
    }

    /** Error texts: "value"/"message" strings inside an "error" object, plus odata-style codes. */
    private static List<String> extractErrorTexts(String chunk) {
        List<String> out = new ArrayList<String>();
        String errorJson = keyedJsonValue(chunk, "error");
        if (errorJson != null) {
            Matcher vm = Pattern.compile("\"(?:value|message)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
                    .matcher(errorJson);
            while (vm.find()) {
                out.add(vm.group(1).replace("\\\"", "\"").replace("\\\\", "\\"));
            }
        }
        return out;
    }

    private static String labelFor(String chunk, int jsonStart) {
        int from = Math.max(0, jsonStart - 300);
        String before = chunk.substring(from, jsonStart).toLowerCase(Locale.ROOT);
        int req = Math.max(before.lastIndexOf("request"), before.lastIndexOf("запрос"));
        int resp = Math.max(before.lastIndexOf("response"), before.lastIndexOf("ответ"));
        if (req < 0 && resp < 0) {
            return "JSON";
        }
        return req > resp ? "Тело запроса" : "Тело ответа";
    }

    private static Map<String, String> extractHeaders(String chunk) {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        String[] lines = chunk.split("\n", -1);
        boolean inHeaderSection = false;
        int sectionBudget = 0;
        for (String rawLine : lines) {
            String line = rawLine.trim();
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.contains("header")) {
                inHeaderSection = true;
                sectionBudget = 15;
                continue;
            }
            Matcher hm = HEADER_LINE.matcher(line);
            if (!hm.matches()) {
                if (sectionBudget > 0) {
                    sectionBudget--;
                    if (sectionBudget == 0) {
                        inHeaderSection = false;
                    }
                }
                continue;
            }
            String key = hm.group(1);
            String keyLower = key.toLowerCase(Locale.ROOT);
            boolean known = KNOWN_HEADERS.contains(keyLower) || key.contains("-");
            if ((inHeaderSection || known) && !lower.startsWith("http")) {
                String value = hm.group(2).trim();
                if (keyLower.equals("authorization") || keyLower.equals("cookie")
                        || keyLower.equals("set-cookie")) {
                            value = "***";
                }
                headers.put(key, value);
                if (sectionBudget > 0) {
                    sectionBudget = 15;
                }
            }
        }
        return headers;
    }
}

package com.komus.loganalyzer.reference;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handbook of order error codes (resource {@code order-error-codes.tsv}, tab-separated
 * code/text, texts kept as in the source handbook).
 *
 * <p>Ambiguities of the source list, resolved explicitly and without losing entries:
 * <ul>
 *   <li>Code 58 has two texts. Both are kept; {@link #findIn} picks one by message
 *       context (cancel wording vs delivery-creation wording) or returns both when
 *       the context does not distinguish them.</li>
 *   <li>Pairs 63/4063, 64/4064, 65/4065 and 900/9000 mean the same thing but are
 *       distinct codes in the handbook — each is kept and decoded as itself.</li>
 *   <li>Texts of 3071/3074 duplicate the code at the start ("3071 Не найден…");
 *       that prefix is stripped on load because output already prints "Код N:".</li>
 * </ul>
 *
 * <p>Matching is deliberately conservative: a number counts as a handbook code
 * only in an explicit error-code context — immediately after a marker word
 * ("код", "код ошибки", code, errorCode, returnCode, responseCode) plus an
 * optional separator. Bare numbers anywhere else (stack-trace line numbers
 * like {@code Protocol.java:142}, versions like {@code jedis-3.8.0}, dates,
 * times, ports, counters) are never decoded: missing a code without context
 * is better than attributing an Elite order code to an unrelated incident.
 */
public final class OrderErrorCodes {

    private static final Pattern NUMBER_TOKEN = Pattern.compile("-?\\d+");
    private static final Pattern CODE_MARKER = Pattern.compile(
            "(?i)(?:код(?:\\s+ошибки)?|error_?code|return_?code|response_?code|code)\\s*[:=#]?\\s*$");

    private final Map<Integer, List<String>> codeToTexts;

    public OrderErrorCodes(Map<Integer, List<String>> codeToTexts) {
        Map<Integer, List<String>> copy = new LinkedHashMap<Integer, List<String>>();
        for (Map.Entry<Integer, List<String>> e : codeToTexts.entrySet()) {
            copy.put(e.getKey(), Collections.unmodifiableList(new ArrayList<String>(e.getValue())));
        }
        this.codeToTexts = Collections.unmodifiableMap(copy);
    }

    private static volatile OrderErrorCodes defaults;

    public static OrderErrorCodes defaults() {
        OrderErrorCodes local = defaults;
        if (local == null) {
            synchronized (OrderErrorCodes.class) {
                if (defaults == null) {
                    defaults = load();
                }
                local = defaults;
            }
        }
        return local;
    }

    static OrderErrorCodes load() {
        Map<Integer, List<String>> map = new LinkedHashMap<Integer, List<String>>();
        InputStream in = OrderErrorCodes.class.getClassLoader().getResourceAsStream("order-error-codes.tsv");
        if (in == null) {
            return new OrderErrorCodes(map);
        }
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                parseLine(line, map);
            }
            reader.close();
        } catch (Exception e) {
            // Handbook is optional at runtime: no codes decoded rather than failing the run.
            return new OrderErrorCodes(new LinkedHashMap<Integer, List<String>>());
        }
        return new OrderErrorCodes(map);
    }

    static void parseLine(String line, Map<Integer, List<String>> map) {
        if (line == null || line.trim().isEmpty()) {
            return;
        }
        int tab = line.indexOf('\t');
        if (tab < 0) {
            return;
        }
        int code;
        try {
            code = Integer.parseInt(line.substring(0, tab).trim());
        } catch (NumberFormatException e) {
            return;
        }
        String text = line.substring(tab + 1).trim();
        // Strip a duplicated leading "<code> " prefix (3071/3074 in the source).
        String prefix = code + " ";
        if (text.startsWith(prefix)) {
            text = text.substring(prefix.length()).trim();
        }
        List<String> texts = map.get(code);
        if (texts == null) {
            texts = new ArrayList<String>();
            map.put(code, texts);
        }
        if (!texts.contains(text)) {
            texts.add(text);
        }
    }

    public int size() {
        return codeToTexts.size();
    }

    public List<String> textsFor(int code) {
        List<String> texts = codeToTexts.get(code);
        return texts == null ? Collections.<String>emptyList() : texts;
    }

    /**
     * Finds handbook codes mentioned in the text in explicit error-code context
     * (see class doc). Tokens glued to digits, '.', '/' or ':' (longer numbers,
     * PKs, dates, times) are skipped, as is any number without a marker word
     * directly before it. Returns matches in order of appearance, at most one per code.
     */
    public List<ErrorCodeMatch> findIn(String text) {
        List<ErrorCodeMatch> result = new ArrayList<ErrorCodeMatch>();
        if (text == null || text.isEmpty()) {
            return result;
        }
        Matcher m = NUMBER_TOKEN.matcher(text);
        List<Integer> seen = new ArrayList<Integer>();
        while (m.find()) {
            if (isGlued(text, m.start(), m.end()) || !hasCodeMarker(text, m.start())) {
                continue;
            }
            long value;
            try {
                value = Long.parseLong(m.group());
            } catch (NumberFormatException e) {
                continue;
            }
            if (value > Integer.MAX_VALUE || value < Integer.MIN_VALUE) {
                continue;
            }
            int code = (int) value;
            if (!codeToTexts.containsKey(code) || seen.contains(code)) {
                continue;
            }
            seen.add(code);
            result.add(new ErrorCodeMatch(code, resolveTexts(code, text)));
        }
        return result;
    }

    /** Marker word ("код", "code", "errorCode", …) directly before the number. */
    private static boolean hasCodeMarker(String text, int tokenStart) {
        int from = Math.max(0, tokenStart - 24);
        return CODE_MARKER.matcher(text.substring(from, tokenStart)).find();
    }

    private static boolean isGlued(String text, int start, int end) {
        if (start > 0) {
            char before = text.charAt(start - 1);
            if (Character.isDigit(before) || before == '.' || before == '/') {
                return true;
            }
            // ':' only glues inside a time (digit ':' token), not in "код 58: …"
            if (before == ':' && start > 1 && Character.isDigit(text.charAt(start - 2))) {
                return true;
            }
        }
        if (end < text.length()) {
            char after = text.charAt(end);
            if (Character.isDigit(after) || after == '.' || after == '/') {
                return true;
            }
            if (after == ':' && end + 1 < text.length() && Character.isDigit(text.charAt(end + 1))) {
                return true;
            }
        }
        return false;
    }

    /** Code 58 is the only ambiguous one: pick by context when the message allows it. */
    List<String> resolveTexts(int code, String message) {
        List<String> texts = textsFor(code);
        if (code != 58 || texts.size() < 2 || message == null) {
            return texts;
        }
        String lower = message.toLowerCase(java.util.Locale.ROOT);
        boolean cancel = lower.contains("отмен");
        boolean deliveryCreated = lower.contains("создана заявка на доставку")
                || lower.contains("вернуть строки из доставки");
        if (cancel && !deliveryCreated) {
            return Collections.singletonList(texts.get(0));
        }
        if (deliveryCreated && !cancel) {
            return Collections.singletonList(texts.get(1));
        }
        return texts;
    }
}

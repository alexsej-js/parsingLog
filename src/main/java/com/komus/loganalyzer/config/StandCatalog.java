package com.komus.loganalyzer.config;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/**
 * Maps short stand codes (e.g. {@code 1.0}, {@code 1.1}) to Hybris base URLs.
 */
public final class StandCatalog {

    public static final String HAC_SCRIPT_PATH = "/hac/console/scripting/execute";

    private final Map<String, String> codeToBaseUrl;

    public StandCatalog(Map<String, String> codeToBaseUrl) {
        this.codeToBaseUrl = Collections.unmodifiableMap(new LinkedHashMap<String, String>(codeToBaseUrl));
    }

    public static StandCatalog defaults() {
        Map<String, String> map = new LinkedHashMap<String, String>();
        map.put("1.0", "https://u5w-s-hybris1.komus.net:9002");
        map.put("1.1", "https://u5w-s-hybris2.komus.net:9002");
        map.put("1.3", "https://u5w-s-hybris4.komus.net:9002");
        map.put("1.4", "https://u5w-s-hybris3.komus.net:9002");
        map.put("2.1", "https://l5j-qa-hybris1.komus.net:9002");
        map.put("3.1", "https://s1q-qa-hybris1.komus.net:9002");
        map.put("3.2", "https://s1q-qa-hybris2.komus.net:9002");
        map.put("m2h-qa-hybris1", "https://m2h-qa-hybris1.komus.net:9002");
        map.put("m2h-qa-hybris2", "https://m2h-qa-hybris2.komus.net:9002");
        return new StandCatalog(map);
    }

    /**
     * Loads {@code stand.<code>=<baseUrl>} from properties, falling back to defaults
     * when none are defined.
     */
    public static StandCatalog fromProperties(Properties props) {
        Map<String, String> map = new TreeMap<String, String>();
        if (props != null) {
            for (String name : props.stringPropertyNames()) {
                if (name.startsWith("stand.") && name.length() > "stand.".length()) {
                    String code = name.substring("stand.".length()).trim();
                    String baseUrl = props.getProperty(name);
                    if (!code.isEmpty() && baseUrl != null && !baseUrl.trim().isEmpty()) {
                        map.put(code, normalizeBaseUrl(baseUrl.trim()));
                    }
                }
            }
        }
        if (map.isEmpty()) {
            return defaults();
        }
        return new StandCatalog(new LinkedHashMap<String, String>(map));
    }

    public Map<String, String> asMap() {
        return codeToBaseUrl;
    }

    public boolean contains(String code) {
        return code != null && codeToBaseUrl.containsKey(code.trim());
    }

    public String resolveHacUrl(String code) {
        String base = codeToBaseUrl.get(code == null ? null : code.trim());
        if (base == null) {
            throw new IllegalArgumentException("Unknown stand code: " + code
                    + ". Known: " + codeToBaseUrl.keySet());
        }
        return toHacUrl(base);
    }

    public static String toHacUrl(String baseOrFullUrl) {
        String url = normalizeBaseUrl(baseOrFullUrl);
        if (url.contains("/hac/")) {
            return url;
        }
        return url + HAC_SCRIPT_PATH;
    }

    public static String normalizeBaseUrl(String url) {
        String trimmed = url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    public void printMenu() {
        System.out.println("Доступные стенды:");
        for (Map.Entry<String, String> e : codeToBaseUrl.entrySet()) {
            System.out.printf("  %-6s → %s%n", e.getKey(), e.getValue());
        }
    }

    /**
     * Asks user for a stand code until a known value is entered.
     */
    public String promptForCode() throws IOException {
        printMenu();
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(System.in, Charset.defaultCharset()));
        while (true) {
            System.out.print("Введите код стенда: ");
            System.out.flush();
            String line = reader.readLine();
            if (line == null) {
                throw new IOException("Stand selection cancelled (EOF)");
            }
            String code = line.trim();
            if (contains(code)) {
                return code;
            }
            System.out.println("Неизвестный код \"" + code + "\". Повторите ввод.");
        }
    }
}

package com.komus.loganalyzer.config;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/**
 * Stand catalog: each stand has a stable internal code, a human display name
 * (team name first, e.g. "Stage") and 1..n node base URLs. Only Stage has
 * several nodes; its console log is fetched from all nodes and glued.
 */
public final class StandCatalog {

    public static final String HAC_SCRIPT_PATH = "/hac/console/scripting/execute";

    /** One stand: stable code, display name and node base URLs (order = node 1..n). */
    public static final class Stand {
        private final String code;
        private final String displayName;
        private final List<String> nodeBaseUrls;

        public Stand(String code, String displayName, List<String> nodeBaseUrls) {
            this.code = code;
            this.displayName = displayName == null || displayName.trim().isEmpty() ? code : displayName;
            List<String> nodes = new ArrayList<String>();
            if (nodeBaseUrls != null) {
                for (String url : nodeBaseUrls) {
                    if (url != null && !url.trim().isEmpty()) {
                        nodes.add(normalizeBaseUrl(url.trim()));
                    }
                }
            }
            if (nodes.isEmpty()) {
                throw new IllegalArgumentException("Stand " + code + " has no nodes");
            }
            this.nodeBaseUrls = Collections.unmodifiableList(nodes);
        }

        public static Stand single(String code, String displayName, String baseUrl) {
            return new Stand(code, displayName, Collections.singletonList(baseUrl));
        }

        public String getCode() { return code; }
        public String getDisplayName() { return displayName; }
        public List<String> getNodeBaseUrls() { return nodeBaseUrls; }
        /** First (primary) node base URL. */
        public String getBaseUrl() { return nodeBaseUrls.get(0); }
        public boolean isMultiNode() { return nodeBaseUrls.size() > 1; }
    }

    private final Map<String, Stand> stands;

    /** Legacy single-node catalog from code → base URL; display name = code. */
    public StandCatalog(Map<String, String> codeToBaseUrl) {
        Map<String, Stand> map = new LinkedHashMap<String, Stand>();
        for (Map.Entry<String, String> e : codeToBaseUrl.entrySet()) {
            map.put(e.getKey(), Stand.single(e.getKey(), e.getKey(), e.getValue()));
        }
        this.stands = Collections.unmodifiableMap(map);
    }

    public StandCatalog(List<Stand> stands) {
        Map<String, Stand> map = new LinkedHashMap<String, Stand>();
        for (Stand s : stands) {
            map.put(s.getCode(), s);
        }
        this.stands = Collections.unmodifiableMap(map);
    }

    public static StandCatalog defaults() {
        List<Stand> list = new ArrayList<Stand>();
        // Stage: the only multi-node stand — 4 nodes glued into one result.
        list.add(new Stand("1.0", "Stage", java.util.Arrays.asList(
                "https://u5w-s-hybris1.komus.net:9002",
                "https://u5w-s-hybris2.komus.net:9002",
                "https://u5w-s-hybris3.komus.net:9002",
                "https://u5w-s-hybris4.komus.net:9002")));
        // Stage2: glued from 4 nodes, same mechanism as Stage.
        list.add(new Stand("f1o-s-hybris1", "Stage2", java.util.Arrays.asList(
                "https://f1o-s-hybris1.komus.net:9002",
                "https://f1o-s-hybris2.komus.net:9002",
                "https://f1o-s-hybris3.komus.net:9002",
                "https://f1o-s-hybris4.komus.net:9002")));
        list.add(Stand.single("m2h-qa-hybris1", "VIP", "https://m2h-qa-hybris1.komus.net:9002"));
        list.add(Stand.single("m2h-qa-hybris2", "VIP · нода 2", "https://m2h-qa-hybris2.komus.net:9002"));
        list.add(Stand.single("2.1", "777", "https://l5j-qa-hybris1.komus.net:9002"));
        list.add(Stand.single("3.1", "Корзина и чекаут", "https://s1q-qa-hybris1.komus.net:9002"));
        list.add(Stand.single("3.2", "Корзина и чекаут · нода 2", "https://s1q-qa-hybris2.komus.net:9002"));
        list.add(Stand.single("f9n-qa-hybris1", "СПК qa", "https://f9n-qa-hybris1.komus.net:9002"));
        list.add(Stand.single("f9n-qa-hybris2", "СПК qa · нода 2", "https://f9n-qa-hybris2.komus.net:9002"));
        list.add(Stand.single("f9n-dev-hybris1", "СПК dev", "https://f9n-dev-hybris1.komus.net:9002"));
        list.add(Stand.single("f9n-dev-hybris2", "СПК dev · нода 2", "https://f9n-dev-hybris2.komus.net:9002"));
        // Single Stage nodes stay selectable on their own (old codes kept).
        list.add(Stand.single("1.1", "Stage · нода 2", "https://u5w-s-hybris2.komus.net:9002"));
        list.add(Stand.single("1.4", "Stage · нода 3", "https://u5w-s-hybris3.komus.net:9002"));
        list.add(Stand.single("1.3", "Stage · нода 4", "https://u5w-s-hybris4.komus.net:9002"));
        // Single Stage2 nodes, like the Stage ones.
        list.add(Stand.single("f1o-s-hybris2", "Stage2 · нода 2", "https://f1o-s-hybris2.komus.net:9002"));
        list.add(Stand.single("f1o-s-hybris3", "Stage2 · нода 3", "https://f1o-s-hybris3.komus.net:9002"));
        list.add(Stand.single("f1o-s-hybris4", "Stage2 · нода 4", "https://f1o-s-hybris4.komus.net:9002"));
        return new StandCatalog(list);
    }

    /**
     * Loads {@code stand.<code>=<baseUrl>} from properties (single-node stands,
     * display name = code), falling back to defaults when none are defined.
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

    /** All stands in catalog order. */
    public List<Stand> stands() {
        return new ArrayList<Stand>(stands.values());
    }

    public Stand find(String code) {
        return code == null ? null : stands.get(code.trim());
    }

    /** Legacy view: code → first node base URL. */
    public Map<String, String> asMap() {
        Map<String, String> map = new LinkedHashMap<String, String>();
        for (Stand s : stands.values()) {
            map.put(s.getCode(), s.getBaseUrl());
        }
        return Collections.unmodifiableMap(map);
    }

    public boolean contains(String code) {
        return code != null && stands.containsKey(code.trim());
    }

    /** Human display name (team name), falling back to the code itself. */
    public String displayName(String code) {
        Stand s = find(code);
        return s == null ? (code == null ? "" : code) : s.getDisplayName();
    }

    /** HAC URL of the first node (legacy single-node behaviour). */
    public String resolveHacUrl(String code) {
        return toHacUrl(require(code).getBaseUrl());
    }

    /** HAC URLs of all nodes, in node order 1..n. */
    public List<String> resolveHacUrls(String code) {
        List<String> out = new ArrayList<String>();
        for (String base : require(code).getNodeBaseUrls()) {
            out.add(toHacUrl(base));
        }
        return out;
    }

    /** Node base URLs in node order 1..n. */
    public List<String> nodeBaseUrls(String code) {
        return require(code).getNodeBaseUrls();
    }

    private Stand require(String code) {
        Stand s = find(code);
        if (s == null) {
            throw new IllegalArgumentException("Unknown stand code: " + code
                    + ". Known: " + stands.keySet());
        }
        return s;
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
        for (Stand s : stands.values()) {
            System.out.printf("  %-16s %s → %s%s%n", s.getCode(), s.getDisplayName(),
                    s.getBaseUrl(),
                    s.isMultiNode() ? " (нод: " + s.getNodeBaseUrls().size() + ")" : "");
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

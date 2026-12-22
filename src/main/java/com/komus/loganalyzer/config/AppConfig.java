package com.komus.loganalyzer.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Application settings loaded from (highest priority first):
 * CLI args → JVM -D → environment variables → config.properties → interactive prompt / defaults.
 */
public final class AppConfig {

    private static final DateTimeFormatter LOG_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final String standCode;
    private final String hacUrl;
    private final java.util.List<String> hacUrls;
    private final String username;
    private final String password;
    private final int tailLines;
    private final String logDate;
    private final int connectTimeoutSeconds;
    private final int readTimeoutSeconds;
    private final int writeTimeoutSeconds;
    private final boolean openReport;
    private final boolean insecureSsl;
    private final Path outputDir;

    private AppConfig(Builder builder) {
        this.standCode = builder.standCode;
        this.hacUrl = builder.hacUrl != null ? builder.hacUrl
                : (builder.hacUrls == null || builder.hacUrls.isEmpty()
                        ? null : builder.hacUrls.get(0));
        this.hacUrls = builder.hacUrls == null || builder.hacUrls.isEmpty()
                ? (builder.hacUrl == null
                        ? java.util.Collections.<String>emptyList()
                        : java.util.Collections.singletonList(builder.hacUrl))
                : java.util.Collections.unmodifiableList(
                        new java.util.ArrayList<String>(builder.hacUrls));
        this.username = builder.username;
        this.password = builder.password;
        this.tailLines = builder.tailLines;
        this.logDate = builder.logDate;
        this.connectTimeoutSeconds = builder.connectTimeoutSeconds;
        this.readTimeoutSeconds = builder.readTimeoutSeconds;
        this.writeTimeoutSeconds = builder.writeTimeoutSeconds;
        this.openReport = builder.openReport;
        this.insecureSsl = builder.insecureSsl;
        this.outputDir = builder.outputDir;
    }

    public String getStandCode() {
        return standCode;
    }

    public String getHacUrl() {
        return hacUrl;
    }

    /** HAC URLs of all stand nodes in node order; single-element for single-node stands. */
    public java.util.List<String> getHacUrls() {
        return hacUrls;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public int getTailLines() {
        return tailLines;
    }

    public String getLogDate() {
        return logDate;
    }

    public int getConnectTimeoutSeconds() {
        return connectTimeoutSeconds;
    }

    public int getReadTimeoutSeconds() {
        return readTimeoutSeconds;
    }

    public int getWriteTimeoutSeconds() {
        return writeTimeoutSeconds;
    }

    public boolean isOpenReport() {
        return openReport;
    }

    public boolean isInsecureSsl() {
        return insecureSsl;
    }

    public Path getOutputDir() {
        return outputDir;
    }

    public void validate() {
        requireNonBlank(hacUrl, "hac.url / --url / --stand / HAC_URL");
        requireNonBlank(username, "hac.username / --username / HAC_USERNAME");
        requireNonBlank(password, "hac.password / --password / HAC_PASSWORD");
        if (tailLines <= 0) {
            throw new IllegalArgumentException("tail.lines must be > 0");
        }
        try {
            // Strict: 8 digits and a real calendar date (the date is embedded into scripts).
            if (logDate == null || !logDate.matches("\\d{8}")) {
                throw new DateTimeParseException("not yyyyMMdd", String.valueOf(logDate), 0);
            }
            LocalDate.parse(logDate, DateTimeFormatter.ofPattern("uuuuMMdd")
                    .withResolverStyle(java.time.format.ResolverStyle.STRICT));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("log.date must be yyyyMMdd, got: " + logDate);
        }
    }

    public static AppConfig fromArgs(String[] args) throws IOException {
        Map<String, String> cli = parseCli(args);
        if (cli.containsKey("help")) {
            printUsage();
            System.exit(0);
        }

        Properties fileProps = loadPropertiesFile(cli.get("config"));
        StandCatalog stands = StandCatalog.fromProperties(fileProps);
        Builder b = new Builder();

        resolveStand(cli, fileProps, stands, b);

        b.username = firstNonBlank(
                cli.get("username"),
                sysOrEnv("hac.username", "HAC_USERNAME"),
                fileProps.getProperty("hac.username"));

        b.password = firstNonBlank(
                cli.get("password"),
                sysOrEnv("hac.password", "HAC_PASSWORD"),
                fileProps.getProperty("hac.password"));

        b.tailLines = parseInt(firstNonBlank(
                cli.get("tail"),
                sysOrEnv("tail.lines", "TAIL_LINES"),
                fileProps.getProperty("tail.lines"),
                "50000"), 50000);

        String date = firstNonBlank(
                cli.get("date"),
                sysOrEnv("log.date", "LOG_DATE"),
                fileProps.getProperty("log.date"));
        b.logDate = (date == null || date.trim().isEmpty())
                ? LocalDate.now().format(LOG_DATE)
                : date.trim();

        b.connectTimeoutSeconds = parseInt(firstNonBlank(
                sysOrEnv("http.connect.timeout.seconds", "HTTP_CONNECT_TIMEOUT"),
                fileProps.getProperty("http.connect.timeout.seconds"),
                "15"), 15);

        b.readTimeoutSeconds = parseInt(firstNonBlank(
                sysOrEnv("http.read.timeout.seconds", "HTTP_READ_TIMEOUT"),
                fileProps.getProperty("http.read.timeout.seconds"),
                "120"), 120);

        b.writeTimeoutSeconds = parseInt(firstNonBlank(
                sysOrEnv("http.write.timeout.seconds", "HTTP_WRITE_TIMEOUT"),
                fileProps.getProperty("http.write.timeout.seconds"),
                "30"), 30);

        String open = firstNonBlank(
                cli.get("open"),
                sysOrEnv("open.report", "OPEN_REPORT"),
                fileProps.getProperty("open.report"),
                "true");
        b.openReport = Boolean.parseBoolean(open);

        b.insecureSsl = parseBoolean(
                cli.get("insecure"),
                sysOrEnv("http.insecure.ssl", "HTTP_INSECURE_SSL"),
                fileProps.getProperty("http.insecure.ssl"),
                false);

        String out = firstNonBlank(cli.get("out"), sysOrEnv("output.dir", "OUTPUT_DIR"), ".");
        b.outputDir = Paths.get(out);

        return new AppConfig(b);
    }

    /**
     * Priority: --url → --stand / env / props → interactive console (unless --no-prompt).
     */
    private static void resolveStand(Map<String, String> cli,
                                     Properties fileProps,
                                     StandCatalog stands,
                                     Builder b) throws IOException {
        String explicitUrl = firstNonBlank(
                cli.get("url"),
                sysOrEnv("hac.url", "HAC_URL"));
        if (explicitUrl != null) {
            b.standCode = firstNonBlank(cli.get("stand"), sysOrEnv("stand.code", "STAND_CODE"));
            b.hacUrl = StandCatalog.toHacUrl(explicitUrl);
            return;
        }

        String standCode = firstNonBlank(
                cli.get("stand"),
                sysOrEnv("stand.code", "STAND_CODE"),
                fileProps.getProperty("stand.code"));

        boolean noPrompt = cli.containsKey("no-prompt")
                || Boolean.parseBoolean(firstNonBlank(
                sysOrEnv("stand.no.prompt", "STAND_NO_PROMPT"),
                "false"));

        if (standCode == null && !noPrompt) {
            standCode = stands.promptForCode();
        }

        if (standCode != null) {
            b.standCode = standCode;
            b.hacUrl = stands.resolveHacUrl(standCode);
            b.hacUrls = stands.resolveHacUrls(standCode);
            return;
        }

        String fallbackUrl = firstNonBlank(fileProps.getProperty("hac.url"));
        if (fallbackUrl != null) {
            b.hacUrl = StandCatalog.toHacUrl(fallbackUrl);
            return;
        }

        throw new IllegalArgumentException(
                "Stand is not selected. Enter a code interactively, or use --stand / --url.");
    }

    static Properties loadPropertiesFile(String explicitPath) throws IOException {
        Properties props = new Properties();
        Path path = explicitPath != null
                ? Paths.get(explicitPath)
                : Paths.get("config.properties");
        if (Files.isRegularFile(path)) {
            try (InputStream in = Files.newInputStream(path)) {
                props.load(in);
            }
            return props;
        }
        try (InputStream in = AppConfig.class.getClassLoader().getResourceAsStream("config.properties")) {
            if (in != null) {
                props.load(in);
            }
        }
        return props;
    }

    private static Map<String, String> parseCli(String[] args) {
        Map<String, String> map = new HashMap<String, String>();
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--help".equals(arg) || "-h".equals(arg)) {
                map.put("help", "true");
                continue;
            }
            if ("--no-prompt".equals(arg)) {
                map.put("no-prompt", "true");
                continue;
            }
            if ("--insecure".equals(arg)) {
                map.put("insecure", "true");
                continue;
            }
            if (!arg.startsWith("--")) {
                throw new IllegalArgumentException("Unknown argument: " + arg + " (use --help)");
            }
            String key = arg.substring(2);
            String value = "true";
            if (i + 1 < args.length && !args[i + 1].startsWith("--")) {
                value = args[++i];
            }
            map.put(key, value);
        }
        return map;
    }

    private static String sysOrEnv(String systemProperty, String envName) {
        String fromSys = System.getProperty(systemProperty);
        if (fromSys != null && !fromSys.trim().isEmpty()) {
            return fromSys.trim();
        }
        String fromEnv = System.getenv(envName);
        if (fromEnv != null && !fromEnv.trim().isEmpty()) {
            return fromEnv.trim();
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) {
                return v.trim();
            }
        }
        return null;
    }

    private static int parseInt(String value, int defaultValue) {
        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }
        return Integer.parseInt(value.trim());
    }

    private static boolean parseBoolean(String cli, String sysOrEnv, String fileProp, boolean defaultValue) {
        String value = firstNonBlank(cli, sysOrEnv, fileProp);
        if (value == null) {
            return defaultValue;
        }
        return Boolean.parseBoolean(value.trim());
    }

    private static void requireNonBlank(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing required setting: " + name
                    + ". See config.properties.example or --help.");
        }
    }

    public static void printUsage() {
        System.out.println("Hybris Log Analyzer");
        System.out.println();
        System.out.println("Usage: java -jar log-analyzer.jar [options]");
        System.out.println("   or: mvn -q exec:java -Dexec.args=\"[options]\"");
        System.out.println();
        System.out.println("Options:");
        System.out.println("  --config <path>     Path to config.properties (default: ./config.properties)");
        System.out.println("  --stand <code>      Stand code, e.g. 1.0 or 1.1 (prompts if omitted)");
        System.out.println("  --url <url>         Full HAC URL or base host (overrides --stand)");
        System.out.println("  --no-prompt         Do not ask for stand interactively");
        System.out.println("  --username <user>   HAC username");
        System.out.println("  --password <pass>   HAC password");
        System.out.println("  --date <yyyyMMdd>   Log file date (default: today)");
        System.out.println("  --tail <n>          Tail line count (default: 50000)");
        System.out.println("  --out <dir>         Output directory (default: .)");
        System.out.println("  --open <true|false> Open report after save (default: true)");
        System.out.println("  --insecure          Disable SSL certificate verification (dev/corp CA only)");
        System.out.println("  -h, --help          Show this help");
        System.out.println();
        System.out.println("Default stands:");
        System.out.println("  1.0 (Stage, 4 ноды) → https://u5w-s-hybris1..4.komus.net:9002");
        System.out.println("  f1o-s-hybris1 (Stage2, 4 ноды) → https://f1o-s-hybris1..4.komus.net:9002");
        System.out.println("  f1o-s-hybris2 (Stage2 · нода 2) → https://f1o-s-hybris2.komus.net:9002");
        System.out.println("  f1o-s-hybris3 (Stage2 · нода 3) → https://f1o-s-hybris3.komus.net:9002");
        System.out.println("  f1o-s-hybris4 (Stage2 · нода 4) → https://f1o-s-hybris4.komus.net:9002");
        System.out.println("  m2h-qa-hybris1 (VIP) → https://m2h-qa-hybris1.komus.net:9002");
        System.out.println("  m2h-qa-hybris2 (VIP · нода 2) → https://m2h-qa-hybris2.komus.net:9002");
        System.out.println("  2.1 (777) → https://l5j-qa-hybris1.komus.net:9002");
        System.out.println("  3.1 (Корзина и чекаут) → https://s1q-qa-hybris1.komus.net:9002");
        System.out.println("  3.2 (Корзина и чекаут · нода 2) → https://s1q-qa-hybris2.komus.net:9002");
        System.out.println("  f9n-qa-hybris1 (СПК qa) → https://f9n-qa-hybris1.komus.net:9002");
        System.out.println("  f9n-qa-hybris2 (СПК qa · нода 2) → https://f9n-qa-hybris2.komus.net:9002");
        System.out.println("  f9n-dev-hybris1 (СПК dev) → https://f9n-dev-hybris1.komus.net:9002");
        System.out.println("  f9n-dev-hybris2 (СПК dev · нода 2) → https://f9n-dev-hybris2.komus.net:9002");
        System.out.println("  1.1 (Stage · нода 2) → https://u5w-s-hybris2.komus.net:9002");
        System.out.println("  1.4 (Stage · нода 3) → https://u5w-s-hybris3.komus.net:9002");
        System.out.println("  1.3 (Stage · нода 4) → https://u5w-s-hybris4.komus.net:9002");
        System.out.println();
        System.out.println("Env: STAND_CODE, HAC_URL, HAC_USERNAME, HAC_PASSWORD, LOG_DATE, TAIL_LINES, HTTP_INSECURE_SSL");
    }

    /** Programmatic entry point (web UI / tests): no CLI args, env or config file involved. */
    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private String standCode;
        private String hacUrl;
        private java.util.List<String> hacUrls;
        private String username;
        private String password;
        private int tailLines = 50000;
        private String logDate;
        private int connectTimeoutSeconds = 15;
        private int readTimeoutSeconds = 120;
        private int writeTimeoutSeconds = 30;
        private boolean openReport = true;
        private boolean insecureSsl = false;
        private Path outputDir = Paths.get(".");

        public Builder standCode(String v) { this.standCode = v; return this; }
        public Builder hacUrl(String v) { this.hacUrl = v; return this; }
        public Builder hacUrls(java.util.List<String> v) { this.hacUrls = v; return this; }
        public Builder username(String v) { this.username = v; return this; }
        public Builder password(String v) { this.password = v; return this; }
        public Builder tailLines(int v) { this.tailLines = v; return this; }
        public Builder logDate(String v) { this.logDate = v; return this; }
        public Builder connectTimeoutSeconds(int v) { this.connectTimeoutSeconds = v; return this; }
        public Builder readTimeoutSeconds(int v) { this.readTimeoutSeconds = v; return this; }
        public Builder writeTimeoutSeconds(int v) { this.writeTimeoutSeconds = v; return this; }
        public Builder openReport(boolean v) { this.openReport = v; return this; }
        public Builder insecureSsl(boolean v) { this.insecureSsl = v; return this; }
        public Builder outputDir(Path v) { this.outputDir = v; return this; }

        public AppConfig build() {
            if (logDate == null || logDate.trim().isEmpty()) {
                logDate = LocalDate.now().format(LOG_DATE);
            }
            return new AppConfig(this);
        }
    }
}

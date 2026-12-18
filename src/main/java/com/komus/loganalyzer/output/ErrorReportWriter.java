package com.komus.loganalyzer.output;

import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.LogEntry;
import com.komus.loganalyzer.model.OrderCartKind;
import com.komus.loganalyzer.model.OrderCartLogEntry;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds and persists the error report; optionally opens it in the system editor.
 */
public final class ErrorReportWriter {

    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    public Path write(Path outputDir,
                      String standCode,
                      String hacUrl,
                      String logDate,
                      int tailLines,
                      List<OrderCartLogEntry> orderCartLogs,
                      List<ErrorGroup> groups) throws IOException {
        Files.createDirectories(outputDir);

        String fileName = "error_logs_" + LocalDateTime.now().format(FILE_TS) + ".txt";
        Path filePath = outputDir.resolve(fileName).toAbsolutePath().normalize();

        String content = buildReport(standCode, hacUrl, logDate, tailLines, orderCartLogs, groups);
        Files.write(filePath, content.getBytes(StandardCharsets.UTF_8));
        return filePath;
    }

    public String buildReport(String standCode,
                              String hacUrl,
                              String logDate,
                              int tailLines,
                              List<OrderCartLogEntry> orderCartLogs,
                              List<ErrorGroup> groups) {
        StringBuilder result = new StringBuilder();
        appendHeader(result, standCode, hacUrl, logDate, tailLines);
        appendOrderCartSection(result, orderCartLogs);
        appendErrorSection(result, groups);
        return result.toString();
    }

    private void appendHeader(StringBuilder result,
                              String standCode,
                              String hacUrl,
                              String logDate,
                              int tailLines) {
        result.append("=== Отчёт по логам Hybris ===\n");
        if (standCode != null && !standCode.trim().isEmpty()) {
            result.append("Стенд: ").append(standCode.trim());
            if (hacUrl != null && !hacUrl.trim().isEmpty()) {
                result.append(" (").append(hacUrl.trim()).append(')');
            }
            result.append('\n');
        } else if (hacUrl != null && !hacUrl.trim().isEmpty()) {
            result.append("HAC: ").append(hacUrl.trim()).append('\n');
        }
        result.append("Дата лога: ").append(logDate)
                .append("  |  строк (tail): ").append(tailLines)
                .append('\n');
        result.append(separatorLine()).append("\n\n");
    }

    private void appendOrderCartSection(StringBuilder result, List<OrderCartLogEntry> orderCartLogs) {
        result.append("=== ЗАКАЗЫ И КОРЗИНЫ ЭЛИТЫ ===\n");
        result.append("Все строки лога, связанные с заказами и корзинами (свежие → старые).\n");

        if (orderCartLogs == null || orderCartLogs.isEmpty()) {
            result.append("Записей не найдено.\n\n");
            result.append(separatorLine()).append("\n\n");
            return;
        }

        Set<String> uniqueIds = new LinkedHashSet<String>();
        for (OrderCartLogEntry oce : orderCartLogs) {
            uniqueIds.addAll(oce.getIds());
        }

        result.append("Всего строк: ").append(orderCartLogs.size());
        result.append("  |  уникальных ID: ").append(uniqueIds.size()).append('\n');

        Map<String, List<OrderCartLogEntry>> byId = new LinkedHashMap<String, List<OrderCartLogEntry>>();
        List<OrderCartLogEntry> withoutId = new ArrayList<OrderCartLogEntry>();

        for (OrderCartLogEntry oce : orderCartLogs) {
            String primaryId = oce.getPrimaryId();
            if (primaryId == null) {
                withoutId.add(oce);
                continue;
            }
            List<OrderCartLogEntry> bucket = byId.get(primaryId);
            if (bucket == null) {
                bucket = new ArrayList<OrderCartLogEntry>();
                byId.put(primaryId, bucket);
            }
            bucket.add(oce);
        }

        java.util.Map<String, com.komus.loganalyzer.model.OrderCartGroup> groupById =
                new java.util.HashMap<String, com.komus.loganalyzer.model.OrderCartGroup>();
        for (com.komus.loganalyzer.model.OrderCartGroup g :
                com.komus.loganalyzer.model.OrderCartGroup.group(orderCartLogs)) {
            if (g.getId() != null) {
                groupById.put(g.getId(), g);
            }
        }
        int cartsWithoutOrder = 0;
        for (com.komus.loganalyzer.model.OrderCartGroup g : groupById.values()) {
            if (g.isCartWithoutOrder()) {
                cartsWithoutOrder++;
            }
        }
        result.append("Корзин, не дошедших до заказа (нет строк заказа с тем же ID): ")
                .append(cartsWithoutOrder).append('\n');

        for (Map.Entry<String, List<OrderCartLogEntry>> e : byId.entrySet()) {
            result.append('\n');
            result.append("--- ID: ").append(e.getKey())
                    .append(" [").append(kindLabel(e.getValue())).append("] ---\n");
            com.komus.loganalyzer.model.OrderCartGroup g = groupById.get(e.getKey());
            if (g != null && g.isCartWithoutOrder()) {
                result.append("НЕ ДОШЛА ДО ЗАКАЗА: есть только строки корзины, строк заказа с этим ID в фрагменте нет.\n");
            }
            if (g != null) {
                for (com.komus.loganalyzer.reference.ErrorCodeMatch match : g.getCodeMatches()) {
                    result.append(match.format()).append('\n');
                }
            }
            for (OrderCartLogEntry oce : e.getValue()) {
                appendOrderCartLine(result, oce);
            }
        }

        if (!withoutId.isEmpty()) {
            result.append('\n');
            result.append("--- Без ID (по ключевым словам заказ/корзина) ---\n");
            for (OrderCartLogEntry oce : withoutId) {
                appendOrderCartLine(result, oce);
            }
        }

        result.append('\n');
        result.append(separatorLine()).append("\n\n");
    }

    private static String separatorLine() {
        StringBuilder line = new StringBuilder(80);
        for (int i = 0; i < 80; i++) {
            line.append('=');
        }
        return line.toString();
    }

    private static String kindLabel(List<OrderCartLogEntry> entries) {
        boolean order = false;
        boolean cart = false;
        for (OrderCartLogEntry oce : entries) {
            if (oce.getKind() == OrderCartKind.ORDER || oce.getKind() == OrderCartKind.ORDER_AND_CART) {
                order = true;
            }
            if (oce.getKind() == OrderCartKind.CART || oce.getKind() == OrderCartKind.ORDER_AND_CART) {
                cart = true;
            }
        }
        if (order && cart) {
            return "ЗАКАЗ + КОРЗИНА";
        }
        if (order) {
            return "ЗАКАЗ";
        }
        if (cart) {
            return "КОРЗИНА";
        }
        return "ЗАКАЗ/КОРЗИНА";
    }

    private void appendOrderCartLine(StringBuilder result, OrderCartLogEntry oce) {
        LogEntry entry = oce.getEntry();
        String kindTag = kindTag(oce.getKind());
        if (entry.isParsed() && !entry.getTimestamp().isEmpty()) {
            result.append(String.format(Locale.ROOT, "%s [%d] %s | %s | %s | %s%n",
                    kindTag,
                    entry.getIndex(),
                    entry.getTimestamp(),
                    entry.getLevel(),
                    entry.getLogger(),
                    entry.getMessage()));
        } else {
            result.append(String.format(Locale.ROOT, "%s [%d] %s%n",
                    kindTag,
                    entry.getIndex(),
                    entry.getMessage()));
        }
        for (com.komus.loganalyzer.reference.ErrorCodeMatch match : oce.getCodeMatches()) {
            result.append("    ").append(match.format()).append('\n');
        }
    }

    private static String kindTag(OrderCartKind kind) {
        if (kind == null) {
            return "[?]";
        }
        switch (kind) {
            case ORDER:
                return "[ЗАКАЗ]";
            case CART:
                return "[КОРЗИНА]";
            case ORDER_AND_CART:
                return "[ЗАКАЗ+КОРЗИНА]";
            default:
                return "[ЗАКАЗ/КОРЗИНА]";
        }
    }

    private void appendErrorSection(StringBuilder result, List<ErrorGroup> groups) {
        result.append("=== ОШИБКИ ===\n");
        result.append("Порядок: свежие → старые; стектрейсы удалены; дубликаты сгруппированы.\n");
        result.append("Уникальных ошибок: ").append(groups == null ? 0 : groups.size()).append("\n\n");

        if (groups == null || groups.isEmpty()) {
            result.append("(ошибок не найдено)\n");
            return;
        }

        int totalOccurrences = 0;
        for (ErrorGroup group : groups) {
            totalOccurrences += group.getCount();
            LogEntry entry = group.getRepresentative();
            // Text markers work without colors (plain txt): critical groups stay visible.
            if (group.getCriticality() == com.komus.loganalyzer.model.Criticality.CRITICAL) {
                result.append("[КРИТИЧНО] ");
            } else if (group.getCriticality() == com.komus.loganalyzer.model.Criticality.HIGH) {
                result.append("[ВАЖНО] ");
            }
            if (group.getCount() > 1) {
                result.append(String.format(Locale.ROOT, "(x%d) ", group.getCount()));
            }
            if (entry.isParsed() && !entry.getTimestamp().isEmpty()) {
                result.append(String.format(Locale.ROOT, "[%d] %s | %s | %s | %s%n",
                        entry.getIndex(),
                        entry.getTimestamp(),
                        entry.getLevel(),
                        entry.getLogger(),
                        entry.getMessage()));
            } else {
                result.append(String.format(Locale.ROOT, "[%d] %s%n",
                        entry.getIndex(),
                        entry.getMessage()));
            }
            if (!group.getExplanation().isEmpty()) {
                result.append("    Что произошло: ").append(group.getExplanation()).append('\n');
            }
            for (com.komus.loganalyzer.reference.ErrorCodeMatch match : group.getCodeMatches()) {
                result.append("    ").append(match.format()).append('\n');
            }
            if (!group.getRootCause().isEmpty()) {
                result.append("    Первопричина: ").append(group.getRootCause()).append('\n');
            }
            if (!group.getContextLines().isEmpty()) {
                result.append("    Контекст инцидента: ")
                        .append(group.getContextLines().size()).append(" строк\n");
            }
        }
        result.append('\n')
                .append("Всего вхождений (до группировки): ").append(totalOccurrences).append('\n');
    }

    public void openInEditor(Path filePath) throws IOException {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            new ProcessBuilder("notepad.exe", filePath.toString())
                    .inheritIO()
                    .start();
            return;
        }
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open(filePath.toFile());
            return;
        }
        throw new IOException("Не удалось открыть файл автоматически: " + filePath);
    }
}

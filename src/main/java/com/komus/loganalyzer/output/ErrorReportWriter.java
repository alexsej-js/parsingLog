package com.komus.loganalyzer.output;

import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.LogEntry;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Builds and persists the error report; optionally opens it in the system editor.
 */
public final class ErrorReportWriter {

    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    public Path write(Path outputDir, String logDate, int tailLines, List<ErrorGroup> groups) throws IOException {
        Files.createDirectories(outputDir);

        String fileName = "error_logs_" + LocalDateTime.now().format(FILE_TS) + ".txt";
        Path filePath = outputDir.resolve(fileName).toAbsolutePath().normalize();

        String content = buildReport(logDate, tailLines, groups);
        Files.write(filePath, content.getBytes(StandardCharsets.UTF_8));
        return filePath;
    }

    public String buildReport(String logDate, int tailLines, List<ErrorGroup> groups) {
        StringBuilder result = new StringBuilder();
        result.append("=== Hybris error report ===\n");
        result.append("log.date=").append(logDate)
                .append("  tail.lines=").append(tailLines)
                .append("  unique.errors=").append(groups == null ? 0 : groups.size())
                .append('\n');
        result.append("Order: newest → oldest; stack-trace lines removed; duplicates collapsed.\n\n");

        if (groups == null || groups.isEmpty()) {
            result.append("(no errors found)\n");
            return result.toString();
        }

        int totalOccurrences = 0;
        for (ErrorGroup group : groups) {
            totalOccurrences += group.getCount();
            LogEntry entry = group.getRepresentative();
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
        }
        result.append('\n')
                .append("Total occurrences (before dedup): ").append(totalOccurrences).append('\n');
        return result.toString();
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
        throw new IOException("Cannot open editor automatically for: " + filePath);
    }
}

package com.komus.loganalyzer;

import com.komus.loganalyzer.client.HacLogClient;
import com.komus.loganalyzer.config.AppConfig;
import com.komus.loganalyzer.filter.ErrorFilter;
import com.komus.loganalyzer.filter.OrderCartFilter;
import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.LogEntry;
import com.komus.loganalyzer.model.OrderCartLogEntry;
import com.komus.loganalyzer.output.ErrorReportWriter;
import com.komus.loganalyzer.parser.LogParser;

import java.nio.file.Path;
import java.util.List;

/**
 * Entry point: fetch Hybris console log via HAC, filter errors, write report.
 */
public final class LogAnalyzerApp {

    private LogAnalyzerApp() {
    }

    public static void main(String[] args) {
        
        try {
            AppConfig config = AppConfig.fromArgs(args);
            config.validate();

            if (config.getStandCode() != null) {
                System.out.println("Стенд: " + config.getStandCode() + " → " + config.getHacUrl());
            } else {
                System.out.println("HAC:   " + config.getHacUrl());
            }
            if (config.isInsecureSsl()) {
                System.out.println("ВНИМАНИЕ: проверка SSL-сертификата отключена (--insecure / http.insecure.ssl)");
            }
            System.out.println("Загрузка console-" + config.getLogDate() + ".log (tail "
                    + config.getTailLines() + ") ...");

            String logText = new HacLogClient(config).fetchConsoleLog();
            List<LogEntry> entries = new LogParser().parse(logText);

            ErrorFilter filter = new ErrorFilter();
            List<LogEntry> errors = filter.findErrors(entries);
            List<ErrorGroup> groups = filter.deduplicate(errors);

            OrderCartFilter orderCartFilter = new OrderCartFilter();
            List<OrderCartLogEntry> orderCartLogs = orderCartFilter.findOrderCartLogs(entries);

            ErrorReportWriter writer = new ErrorReportWriter();
            Path report = writer.write(
                    config.getOutputDir(),
                    config.getStandCode(),
                    config.getHacUrl(),
                    config.getLogDate(),
                    config.getTailLines(),
                    orderCartLogs,
                    groups);

            System.out.println("Строк лога:     " + entries.size());
            System.out.println("Заказы/корзины: " + orderCartLogs.size());
            System.out.println("Ошибки:         " + errors.size() + " (уникальных: " + groups.size() + ")");
            System.out.println("Отчёт:          " + report);

            if (config.isOpenReport()) {
                try {
                    writer.openInEditor(report);
                    System.out.println("Отчёт открыт в редакторе.");
                } catch (Exception openEx) {
                    System.err.println("Не удалось открыть отчёт автоматически: " + openEx.getMessage());
                }
            }
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            AppConfig.printUsage();
            System.exit(2);
        } catch (Exception e) {
            System.err.println("Ошибка: " + e.getMessage());
            if (isSslTrustError(e)) {
                System.err.println();
                System.err.println("Подсказка: JVM не доверяет SSL-сертификату стенда.");
                System.err.println("  - укажите http.insecure.ssl=true в config.properties");
                System.err.println("  - или запустите с флагом: --insecure");
                System.err.println("  - или задайте env: HTTP_INSECURE_SSL=true");
            }
            e.printStackTrace(System.err);
            System.exit(1);
        }
    }

    private static boolean isSslTrustError(Throwable e) {
        while (e != null) {
            String msg = e.getMessage();
            if (msg != null && (msg.contains("PKIX path building failed")
                    || msg.contains("unable to find valid certification path"))) {
                return true;
            }
            e = e.getCause();
        }
        return false;
    }
}

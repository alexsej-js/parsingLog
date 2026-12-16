package com.komus.loganalyzer;

import com.komus.loganalyzer.config.AppConfig;
import com.komus.loganalyzer.output.ErrorReportWriter;
import com.komus.loganalyzer.service.LogAnalysisResult;
import com.komus.loganalyzer.service.LogAnalysisService;
import com.komus.loganalyzer.web.LocalLogServer;

import java.nio.file.Path;

/**
 * Entry point: fetch Hybris console log via HAC, filter errors, write report.
 * With {@code --web} starts the local web UI instead (see {@link LocalLogServer}).
 */
public final class LogAnalyzerApp {

    private LogAnalyzerApp() {
    }

    public static void main(String[] args) {
        if (args.length > 0 && "--web".equals(args[0])) {
            try {
                LocalLogServer.main(tailArgs(args));
            } catch (Exception e) {
                System.err.println("Ошибка веб-режима: " + e.getMessage());
                System.exit(1);
            }
            return;
        }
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

            LogAnalysisResult result = new LogAnalysisService().run(config);

            ErrorReportWriter writer = new ErrorReportWriter();
            Path report = writer.write(
                    config.getOutputDir(),
                    result.getStandCode(),
                    result.getHacUrl(),
                    result.getLogDate(),
                    result.getTailLines(),
                    result.getOrderCartLogs(),
                    result.getErrorGroups());

            System.out.println("Строк лога:     " + result.getTotalLines());
            System.out.println("Заказы/корзины: " + result.getOrderCartLogs().size());
            System.out.println("Ошибки:         " + result.getErrorOccurrences()
                    + " (уникальных: " + result.getErrorGroups().size() + ")");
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
                System.err.println("  - установите корпоративный CA в truststore JVM (-Djavax.net.ssl.trustStore=...)");
                System.err.println("  - или, понимая риск перехвата credentials, укажите http.insecure.ssl=true / --insecure");
            }
            e.printStackTrace(System.err);
            System.exit(1);
        }
    }

    private static String[] tailArgs(String[] args) {
        String[] rest = new String[args.length - 1];
        System.arraycopy(args, 1, rest, 0, rest.length);
        return rest;
    }

    static boolean isSslTrustError(Throwable e) {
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

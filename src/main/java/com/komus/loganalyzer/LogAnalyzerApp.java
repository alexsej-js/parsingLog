package com.komus.loganalyzer;

import com.komus.loganalyzer.client.HacLogClient;
import com.komus.loganalyzer.config.AppConfig;
import com.komus.loganalyzer.filter.ErrorFilter;
import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.model.LogEntry;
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
                System.out.println("Stand: " + config.getStandCode() + " → " + config.getHacUrl());
            } else {
                System.out.println("HAC:   " + config.getHacUrl());
            }
            System.out.println("Fetching console-" + config.getLogDate() + ".log (tail "
                    + config.getTailLines() + ") ...");

            String logText = new HacLogClient(config).fetchConsoleLog();
            List<LogEntry> entries = new LogParser().parse(logText);

            ErrorFilter filter = new ErrorFilter();
            List<LogEntry> errors = filter.findErrors(entries);
            List<ErrorGroup> groups = filter.deduplicate(errors);

            ErrorReportWriter writer = new ErrorReportWriter();
            Path report = writer.write(config.getOutputDir(), config.getLogDate(), config.getTailLines(), groups);

            System.out.println("Parsed lines: " + entries.size());
            System.out.println("Error hits:   " + errors.size() + " (unique: " + groups.size() + ")");
            System.out.println("Report:       " + report);

            if (config.isOpenReport()) {
                try {
                    writer.openInEditor(report);
                    System.out.println("Report opened in editor.");
                } catch (Exception openEx) {
                    System.err.println("Could not open report automatically: " + openEx.getMessage());
                }
            }
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            AppConfig.printUsage();
            System.exit(2);
        } catch (Exception e) {
            System.err.println("Failed: " + e.getMessage());
            e.printStackTrace(System.err);
            System.exit(1);
        }
    }
}

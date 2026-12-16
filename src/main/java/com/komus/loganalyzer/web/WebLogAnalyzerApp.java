package com.komus.loganalyzer.web;

/** Standalone entry point for the local web UI (same as {@code --web} on the main jar). */
public final class WebLogAnalyzerApp {
    private WebLogAnalyzerApp() {
    }

    public static void main(String[] args) throws Exception {
        LocalLogServer.main(args);
    }
}

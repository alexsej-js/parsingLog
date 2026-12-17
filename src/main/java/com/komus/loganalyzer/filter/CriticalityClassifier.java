package com.komus.loganalyzer.filter;

import com.komus.loganalyzer.model.Criticality;
import com.komus.loganalyzer.model.LogEntry;

import java.util.Locale;

/**
 * Transparent criticality rules — the single place they live. No config, no ML.
 *
 * <ol>
 *   <li>OutOfMemoryError / StackOverflowError anywhere in root cause or header → CRITICAL.</li>
 *   <li>FATAL → CRITICAL.</li>
 *   <li>ERROR → HIGH; repeated as a group 3+ times → CRITICAL.</li>
 *   <li>WARN (or keyword incidents of other levels) → NORMAL; repeated 5+ times → HIGH.</li>
 * </ol>
 */
public final class CriticalityClassifier {

    private CriticalityClassifier() {
    }

    public static Criticality classify(LogEntry head, String rootCause, int groupCount) {
        String text = ((rootCause == null ? "" : rootCause) + " "
                + (head == null ? "" : head.getMessage())).toLowerCase(Locale.ROOT);
        if (text.contains("outofmemoryerror") || text.contains("stackoverflowerror")) {
            return Criticality.CRITICAL;
        }
        String level = head == null || head.getLevel() == null
                ? "" : head.getLevel().toUpperCase(Locale.ROOT);
        if ("FATAL".equals(level)) {
            return Criticality.CRITICAL;
        }
        if ("ERROR".equals(level)) {
            return groupCount >= 3 ? Criticality.CRITICAL : Criticality.HIGH;
        }
        return groupCount >= 5 ? Criticality.HIGH : Criticality.NORMAL;
    }
}

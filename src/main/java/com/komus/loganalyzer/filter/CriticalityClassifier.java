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

    /**
     * Codes that raise the floor to HIGH (never straight to CRITICAL on their own):
     * 500 — Informix DB error; 900/9000 — ИС «Элита» answer timeout;
     * 59/3031/3039/3040/3077 — order/line/stock locks (blocked in another session
     * or lock-attempt overflow). Infrastructure/contention codes, per handbook texts.
     */
    private static final java.util.Set<Integer> SEVERE_CODES = new java.util.HashSet<Integer>(
            java.util.Arrays.asList(500, 900, 9000, 59, 3031, 3039, 3040, 3077));

    public static Criticality classify(LogEntry head, String rootCause, int groupCount,
                                       java.util.Collection<Integer> errorCodes) {
        Criticality base = classify(head, rootCause, groupCount);
        if (base == Criticality.NORMAL && errorCodes != null) {
            for (Integer code : errorCodes) {
                if (SEVERE_CODES.contains(code)) {
                    return Criticality.HIGH;
                }
            }
        }
        return base;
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

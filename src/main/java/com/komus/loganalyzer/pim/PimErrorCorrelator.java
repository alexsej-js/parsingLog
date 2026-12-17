package com.komus.loganalyzer.pim;

import com.komus.loganalyzer.model.ErrorGroup;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Links PIM messages to main-log error groups. Link criteria: the same
 * exception type, or the same meaningful error-message text (a whole long
 * sentence fragment, not common short words). PIM does not handle orders,
 * so order numbers and the order-error handbook codes never link PIM to
 * the main log, and bare number or time coincidences are deliberately NOT
 * links; close time (modulo whole-hour timezone offsets between the UTC
 * PIM {@code @timestamp} and the local main-log time) only confirms a
 * text/exception link, never creates one.
 */
public final class PimErrorCorrelator {

    /** One established link between a PIM message and a main-log error group. */
    public static final class Correlation {
        private final int pimIndex;
        private final Integer pimStatus;
        private final String groupSummary;
        private final List<String> reasons;

        Correlation(int pimIndex, Integer pimStatus, String groupSummary, List<String> reasons) {
            this.pimIndex = pimIndex;
            this.pimStatus = pimStatus;
            this.groupSummary = groupSummary;
            this.reasons = reasons;
        }

        public int getPimIndex() { return pimIndex; }
        public Integer getPimStatus() { return pimStatus; }
        public String getGroupSummary() { return groupSummary; }
        public List<String> getReasons() { return reasons; }
    }

    private static final Pattern EXCEPTION = Pattern.compile("([A-Za-z_$][\\w.$]*?(?:Exception|Error))\\b");

    private PimErrorCorrelator() { }

    public static List<Correlation> correlate(List<ErrorGroup> groups, List<PimMessage> pimMessages) {
        List<Correlation> out = new ArrayList<Correlation>();
        if (groups == null || pimMessages == null) {
            return out;
        }
        for (PimMessage pim : pimMessages) {
            for (ErrorGroup group : groups) {
                List<String> reasons = linkReasons(group, pim);
                if (!reasons.isEmpty()) {
                    out.add(new Correlation(pim.getIndex(), pim.getStatusCode(),
                            groupSummary(group), reasons));
                }
            }
        }
        return out;
    }

    private static final int MIN_FRAGMENT_LENGTH = 40;

    private static List<String> linkReasons(ErrorGroup group, PimMessage pim) {
        List<String> reasons = new ArrayList<String>();
        String groupText = groupText(group);
        for (String ex : pim.getExceptionNames()) {
            if (groupText.contains(ex)) {
                reasons.add("одинаковое исключение " + ex);
                break;
            }
        }
        String shared = sharedErrorFragment(groupText, pim);
        if (shared != null) {
            reasons.add("общий текст ошибки: «" + shared + "»");
        }
        if (!reasons.isEmpty() && timesConfirm(group, pim)) {
            reasons.add("время совпадает (с точностью до часового пояса)");
        }
        return reasons;
    }

    /**
     * A long normalized sentence fragment present in both the PIM error text
     * (odataResponse.error.message.value, or the raw message as fallback) and
     * the main-log group text. Short/common fragments never qualify.
     */
    private static String sharedErrorFragment(String groupText, PimMessage pim) {
        String normalizedGroup = normalize(groupText);
        List<String> sources = pim.getErrorTexts().isEmpty()
                ? java.util.Collections.singletonList(pim.getRawText())
                : pim.getErrorTexts();
        for (String source : sources) {
            for (String sentence : source.split("(?<=[.!?])\\s+")) {
                String fragment = normalize(sentence);
                if (fragment.length() >= MIN_FRAGMENT_LENGTH
                        && normalizedGroup.contains(fragment)) {
                    return sentence.trim().length() > 110
                            ? sentence.trim().substring(0, 110) + "…" : sentence.trim();
                }
            }
            String whole = normalize(source);
            if (whole.length() >= MIN_FRAGMENT_LENGTH && normalizedGroup.contains(whole)) {
                return source.trim().length() > 110 ? source.trim().substring(0, 110) + "…" : source.trim();
            }
        }
        return null;
    }

    private static String normalize(String text) {
        return text.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    /**
     * True when both timestamps parse and agree within 5 minutes after
     * removing a whole-hour timezone offset (PIM logs UTC, main log local).
     */
    private static boolean timesConfirm(ErrorGroup group, PimMessage pim) {
        if (group.getRepresentative() == null) {
            return false;
        }
        java.time.LocalDateTime pimTime = parseTime(pim.getTimestamp());
        java.time.LocalDateTime mainTime = parseTime(group.getRepresentative().getTimestamp());
        if (pimTime == null || mainTime == null) {
            return false;
        }
        long diff = Math.abs(java.time.Duration.between(pimTime, mainTime).getSeconds());
        long mod = diff % 3600;
        return mod <= 300 || 3600 - mod <= 300;
    }

    private static java.time.LocalDateTime parseTime(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim().replace('/', '-').replace('T', ' ').replaceAll("Z$", "");
        String[] patterns = {"yyyy-MM-dd HH:mm:ss.SSS", "yyyy-MM-dd HH:mm:ss"};
        for (String pattern : patterns) {
            try {
                return java.time.LocalDateTime.parse(t,
                        java.time.format.DateTimeFormatter.ofPattern(pattern));
            } catch (RuntimeException ignored) {
                // try next pattern
            }
        }
        return null;
    }

    private static String groupText(ErrorGroup group) {
        StringBuilder sb = new StringBuilder();
        if (group.getRootCause() != null) {
            sb.append(group.getRootCause()).append('\n');
        }
        if (group.getRepresentative() != null) {
            sb.append(group.getRepresentative().getMessage()).append('\n');
        }
        for (String line : group.getContextLines()) {
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private static String groupSummary(ErrorGroup group) {
        String summary = group.getRootCause() == null ? "" : group.getRootCause().trim();
        if (summary.isEmpty() && group.getRepresentative() != null) {
            summary = group.getRepresentative().getMessage() == null ? ""
                    : group.getRepresentative().getMessage().trim();
        }
        if (summary.isEmpty()) {
            for (String line : group.getContextLines()) {
                if (line != null && !line.trim().isEmpty()) {
                    summary = line.trim();
                    break;
                }
            }
        }
        if (summary.isEmpty() && group.getRepresentative() != null) {
            String ts = group.getRepresentative().getTimestamp();
            String logger = group.getRepresentative().getLogger();
            summary = ((ts == null ? "" : ts) + " " + (logger == null ? "" : logger)).trim();
        }
        if (summary.isEmpty()) {
            summary = "инцидент основного лога (без заголовка)";
        }
        return summary.length() > 160 ? summary.substring(0, 160) + "…" : summary;
    }

    /** Exception simple-names found in a text (used for tests/diagnostics). */
    static Set<String> extractExceptionNames(String text) {
        Set<String> names = new LinkedHashSet<String>();
        Matcher m = EXCEPTION.matcher(text == null ? "" : text);
        while (m.find()) {
            String fq = m.group(1);
            int dot = fq.lastIndexOf('.');
            names.add(dot >= 0 ? fq.substring(dot + 1) : fq);
        }
        return names;
    }
}

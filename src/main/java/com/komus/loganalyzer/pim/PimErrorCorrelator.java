package com.komus.loganalyzer.pim;

import com.komus.loganalyzer.model.ErrorGroup;
import com.komus.loganalyzer.reference.ErrorCodeMatch;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Links PIM messages to main-log error groups. A link requires a shared
 * meaningful identifier: the same order-error handbook code, the same
 * exception type, or the same order/cart number. Time proximity alone is
 * deliberately NOT a link (the two logs run on the same wall clock).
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

    private static final Pattern ORDER_ID = Pattern.compile(
            "(?i)(?:order|cart|заказ\\w*)[^0-9\\n]{0,24}?(\\d{6,})");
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

    private static List<String> linkReasons(ErrorGroup group, PimMessage pim) {
        List<String> reasons = new ArrayList<String>();
        Set<Integer> groupCodes = new LinkedHashSet<Integer>();
        for (ErrorCodeMatch m : group.getCodeMatches()) {
            groupCodes.add(Integer.valueOf(m.getCode()));
        }
        for (ErrorCodeMatch m : pim.getCodeMatches()) {
            if (groupCodes.contains(Integer.valueOf(m.getCode()))) {
                reasons.add("общий код ошибки " + m.getCode() + " из справочника");
                break;
            }
        }
        String groupText = groupText(group);
        for (String ex : pim.getExceptionNames()) {
            if (groupText.contains(ex)) {
                reasons.add("одинаковое исключение " + ex);
                break;
            }
        }
        Set<String> groupOrders = extractOrderIds(groupText);
        for (String orderId : pim.getOrderIds()) {
            if (groupOrders.contains(orderId)) {
                reasons.add("тот же заказ/корзина " + orderId);
                break;
            }
        }
        return reasons;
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
        String summary = group.getRootCause();
        if (summary == null || summary.trim().isEmpty()) {
            summary = group.getRepresentative() == null ? "ошибка"
                    : group.getRepresentative().getMessage();
        }
        summary = summary.trim();
        return summary.length() > 160 ? summary.substring(0, 160) + "…" : summary;
    }

    private static Set<String> extractOrderIds(String text) {
        Set<String> ids = new LinkedHashSet<String>();
        Matcher m = ORDER_ID.matcher(text);
        while (m.find()) {
            ids.add(m.group(1));
        }
        return ids;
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

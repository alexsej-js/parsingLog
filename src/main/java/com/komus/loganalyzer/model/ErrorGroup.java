package com.komus.loganalyzer.model;

/**
 * Aggregated error group after deduplication.
 */
public final class ErrorGroup {

    private final LogEntry representative;
    private final int count;
    private final String rootCause;
    private final java.util.List<String> contextLines;
    private final Criticality criticality;
    private final String explanation;
    private final String fullExplanation;
    private final java.util.List<com.komus.loganalyzer.reference.ErrorCodeMatch> codeMatches;

    public ErrorGroup(LogEntry representative, int count) {
        this(representative, count, "", null);
    }

    public ErrorGroup(LogEntry representative, int count, String rootCause,
                      java.util.List<String> contextLines) {
        this(representative, count, rootCause, contextLines, Criticality.NORMAL, "");
    }

    public ErrorGroup(LogEntry representative, int count, String rootCause,
                      java.util.List<String> contextLines,
                      Criticality criticality, String explanation) {
        this.representative = representative;
        this.count = count;
        this.rootCause = rootCause == null ? "" : rootCause;
        this.contextLines = contextLines == null
                ? java.util.Collections.<String>emptyList()
                : java.util.Collections.unmodifiableList(new java.util.ArrayList<String>(contextLines));
        this.criticality = criticality == null ? Criticality.NORMAL : criticality;
        this.explanation = explanation == null ? "" : explanation;
        this.fullExplanation = "";
        this.codeMatches = java.util.Collections.emptyList();
    }

    public ErrorGroup(LogEntry representative, int count, String rootCause,
                      java.util.List<String> contextLines,
                      Criticality criticality, String explanation,
                      java.util.List<com.komus.loganalyzer.reference.ErrorCodeMatch> codeMatches) {
        this(representative, count, rootCause, contextLines, criticality, explanation,
                codeMatches, null);
    }

    public ErrorGroup(LogEntry representative, int count, String rootCause,
                      java.util.List<String> contextLines,
                      Criticality criticality, String explanation,
                      java.util.List<com.komus.loganalyzer.reference.ErrorCodeMatch> codeMatches,
                      String fullExplanation) {
        this.representative = representative;
        this.count = count;
        this.rootCause = rootCause == null ? "" : rootCause;
        this.contextLines = contextLines == null
                ? java.util.Collections.<String>emptyList()
                : java.util.Collections.unmodifiableList(new java.util.ArrayList<String>(contextLines));
        this.criticality = criticality == null ? Criticality.NORMAL : criticality;
        this.explanation = explanation == null ? "" : explanation;
        this.fullExplanation = fullExplanation == null ? "" : fullExplanation;
        this.codeMatches = codeMatches == null
                ? java.util.Collections.<com.komus.loganalyzer.reference.ErrorCodeMatch>emptyList()
                : java.util.Collections.unmodifiableList(
                        new java.util.ArrayList<com.komus.loganalyzer.reference.ErrorCodeMatch>(codeMatches));
    }

    public LogEntry getRepresentative() {
        return representative;
    }

    public int getCount() {
        return count;
    }

    /** Root cause (last Caused by) of the representative incident, if any. */
    public String getRootCause() {
        return rootCause;
    }

    /** Attached context lines of the representative incident (exceptions, stack frames). */
    public java.util.List<String> getContextLines() {
        return contextLines;
    }

    public Criticality getCriticality() {
        return criticality;
    }

    /** Short human-readable Russian explanation of the group, if computed. */
    public String getExplanation() {
        return explanation;
    }

    /** Untruncated explanation (no 170-char fallback cut); falls back to {@link #getExplanation()}. */
    public String getFullExplanation() {
        return fullExplanation.isEmpty() ? explanation : fullExplanation;
    }

    /** True when the expanded view has more than the collapsed one. */
    public boolean hasMoreDetail() {
        return !getFullExplanation().equals(explanation) || !contextLines.isEmpty();
    }

    /** Handbook order error codes recognized in the representative incident. */
    public java.util.List<com.komus.loganalyzer.reference.ErrorCodeMatch> getCodeMatches() {
        return codeMatches;
    }
}

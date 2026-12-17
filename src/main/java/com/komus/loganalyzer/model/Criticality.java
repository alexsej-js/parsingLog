package com.komus.loganalyzer.model;

/** Human-facing criticality of an error group. Declaration order = display order (worst first). */
public enum Criticality {
    CRITICAL("Критично"),
    HIGH("Важно"),
    NORMAL("Обычное");

    private final String labelRu;

    Criticality(String labelRu) {
        this.labelRu = labelRu;
    }

    public String getLabelRu() {
        return labelRu;
    }
}

package com.komus.loganalyzer.kibana;

/** One Kibana hit for an OMS order lookup, fields as found in {@code _source}. */
public final class OmsHit {

    private final String timestamp;
    private final String specificationNumber;
    private final String sourceSystem;
    private final String original;
    private final String rawSource;

    public OmsHit(String timestamp, String specificationNumber, String sourceSystem,
                  String original, String rawSource) {
        this.timestamp = timestamp == null ? "" : timestamp;
        this.specificationNumber = specificationNumber == null ? "" : specificationNumber;
        this.sourceSystem = sourceSystem == null ? "" : sourceSystem;
        this.original = original == null ? "" : original;
        this.rawSource = rawSource == null ? "" : rawSource;
    }

    public String getTimestamp() { return timestamp; }
    public String getSpecificationNumber() { return specificationNumber; }
    public String getSourceSystem() { return sourceSystem; }
    public String getOriginal() { return original; }
    /** Full _source JSON, used as an honest fallback when known fields are absent. */
    public String getRawSource() { return rawSource; }
}

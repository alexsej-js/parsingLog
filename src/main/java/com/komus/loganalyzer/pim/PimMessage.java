package com.komus.loganalyzer.pim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One structured PIM message: status, headers, JSON bodies and raw fallback text. */
public final class PimMessage {

    /** One extracted JSON block with its role label and flattened top-level pairs. */
    public static final class JsonBlock {
        private final String label;
        private final String pretty;
        private final List<String[]> topLevelPairs;

        public JsonBlock(String label, String pretty, List<String[]> topLevelPairs) {
            this.label = label;
            this.pretty = pretty;
            this.topLevelPairs = topLevelPairs == null ? Collections.<String[]>emptyList()
                    : Collections.unmodifiableList(new ArrayList<String[]>(topLevelPairs));
        }

        public String getLabel() { return label; }
        public String getPretty() { return pretty; }
        public List<String[]> getTopLevelPairs() { return topLevelPairs; }
        public boolean isObject() { return pretty.trim().startsWith("{"); }
    }

    private final int index;
    private final String timestamp;
    private final Integer statusCode;
    private final Map<String, String> headers;
    private final List<JsonBlock> jsonBlocks;
    private final String rawText;
    private final Set<String> exceptionNames;
    private final java.util.List<String> errorTexts;
    private String method;
    private String direction;
    private String interfaceNumber;

    public PimMessage(int index, String timestamp, Integer statusCode, Map<String, String> headers,
                      List<JsonBlock> jsonBlocks, String rawText,
                      Set<String> exceptionNames) {
        this(index, timestamp, statusCode, headers, jsonBlocks, rawText, exceptionNames, null);
    }

    public PimMessage(int index, String timestamp, Integer statusCode, Map<String, String> headers,
                      List<JsonBlock> jsonBlocks, String rawText,
                      Set<String> exceptionNames, java.util.List<String> errorTexts) {
        this.index = index;
        this.timestamp = timestamp == null ? "" : timestamp;
        this.statusCode = statusCode;
        this.headers = headers == null ? Collections.<String, String>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, String>(headers));
        this.jsonBlocks = jsonBlocks == null ? Collections.<JsonBlock>emptyList()
                : Collections.unmodifiableList(new ArrayList<JsonBlock>(jsonBlocks));
        this.rawText = rawText == null ? "" : rawText;
        this.exceptionNames = exceptionNames == null ? Collections.<String>emptySet()
                : Collections.unmodifiableSet(new LinkedHashSet<String>(exceptionNames));
        this.errorTexts = errorTexts == null ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(errorTexts));
        this.method = "";
        this.direction = "";
        this.interfaceNumber = "";
    }

    public PimMessage withMethodDirection(String method, String direction) {
        PimMessage copy = new PimMessage(index, timestamp, statusCode, headers, jsonBlocks,
                rawText, exceptionNames, errorTexts);
        copy.method = method == null ? "" : method;
        copy.direction = direction == null ? "" : direction;
        return copy;
    }

    public PimMessage withInterfaceNumber(String value) {
        PimMessage copy = new PimMessage(index, timestamp, statusCode, headers, jsonBlocks,
                rawText, exceptionNames, errorTexts);
        copy.method = this.method;
        copy.direction = this.direction;
        copy.interfaceNumber = value == null ? "" : value;
        return copy;
    }

    public static PimMessage rawOnly(int index, String rawText) {
        return new PimMessage(index, "", null, null, null, rawText, null);
    }

    public int getIndex() { return index; }
    public String getTimestamp() { return timestamp; }
    public Integer getStatusCode() { return statusCode; }
    public Map<String, String> getHeaders() { return headers; }
    public List<JsonBlock> getJsonBlocks() { return jsonBlocks; }
    public String getRawText() { return rawText; }
    public Set<String> getExceptionNames() { return exceptionNames; }
    /** Error message texts found in the message (e.g. odataResponse.error.message.value). */
    public java.util.List<String> getErrorTexts() { return errorTexts; }
    public String getMethod() { return method == null ? "" : method; }
    public String getDirection() { return direction == null ? "" : direction; }
    /** Interface number explicitly stated in the message, or "" when absent. */
    public String getInterfaceNumber() { return interfaceNumber == null ? "" : interfaceNumber; }

    public boolean isErrorStatus() {
        return statusCode != null && statusCode.intValue() >= 400 && statusCode.intValue() <= 599;
    }

    public boolean hasStructure() {
        return statusCode != null || !headers.isEmpty() || !jsonBlocks.isEmpty();
    }
}

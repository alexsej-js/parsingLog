package com.komus.loganalyzer.pim;

import com.komus.loganalyzer.reference.ErrorCodeMatch;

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
    private final Set<String> orderIds;
    private final Set<String> exceptionNames;
    private final List<ErrorCodeMatch> codeMatches;

    public PimMessage(int index, String timestamp, Integer statusCode, Map<String, String> headers,
                      List<JsonBlock> jsonBlocks, String rawText, Set<String> orderIds,
                      Set<String> exceptionNames, List<ErrorCodeMatch> codeMatches) {
        this.index = index;
        this.timestamp = timestamp == null ? "" : timestamp;
        this.statusCode = statusCode;
        this.headers = headers == null ? Collections.<String, String>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, String>(headers));
        this.jsonBlocks = jsonBlocks == null ? Collections.<JsonBlock>emptyList()
                : Collections.unmodifiableList(new ArrayList<JsonBlock>(jsonBlocks));
        this.rawText = rawText == null ? "" : rawText;
        this.orderIds = orderIds == null ? Collections.<String>emptySet()
                : Collections.unmodifiableSet(new LinkedHashSet<String>(orderIds));
        this.exceptionNames = exceptionNames == null ? Collections.<String>emptySet()
                : Collections.unmodifiableSet(new LinkedHashSet<String>(exceptionNames));
        this.codeMatches = codeMatches == null ? Collections.<ErrorCodeMatch>emptyList()
                : Collections.unmodifiableList(new ArrayList<ErrorCodeMatch>(codeMatches));
    }

    public static PimMessage rawOnly(int index, String rawText) {
        return new PimMessage(index, "", null, null, null, rawText, null, null, null);
    }

    public int getIndex() { return index; }
    public String getTimestamp() { return timestamp; }
    public Integer getStatusCode() { return statusCode; }
    public Map<String, String> getHeaders() { return headers; }
    public List<JsonBlock> getJsonBlocks() { return jsonBlocks; }
    public String getRawText() { return rawText; }
    public Set<String> getOrderIds() { return orderIds; }
    public Set<String> getExceptionNames() { return exceptionNames; }
    public List<ErrorCodeMatch> getCodeMatches() { return codeMatches; }

    public boolean isErrorStatus() {
        return statusCode != null && statusCode.intValue() >= 400 && statusCode.intValue() <= 599;
    }

    public boolean hasStructure() {
        return statusCode != null || !headers.isEmpty() || !jsonBlocks.isEmpty();
    }
}

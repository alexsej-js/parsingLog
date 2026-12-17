package com.komus.loganalyzer.reference;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One recognized order error code in a log message, with its handbook text(s). */
public final class ErrorCodeMatch {

    private final int code;
    private final List<String> texts;

    public ErrorCodeMatch(int code, List<String> texts) {
        this.code = code;
        this.texts = texts == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(texts));
    }

    public int getCode() { return code; }
    public List<String> getTexts() { return texts; }

    /** "Код N: text" or, for ambiguous codes, "Код N: text1 / text2". */
    public String format() {
        StringBuilder sb = new StringBuilder("Код ").append(code).append(": ");
        for (int i = 0; i < texts.size(); i++) {
            if (i > 0) {
                sb.append(" / ");
            }
            sb.append(texts.get(i));
        }
        return sb.toString();
    }
}

package com.komus.loganalyzer.pim;

import java.util.ArrayList;
import java.util.List;

/**
 * Minimal tolerant JSON helpers (no external dependency): find balanced JSON
 * blocks in free text, pretty-print them and list top-level key/value pairs.
 * Anything unparsable is simply skipped by callers (raw text is kept anyway).
 */
final class JsonSupport {

    private JsonSupport() { }

    static final class Found {
        final int start;
        final int end; // exclusive
        final String text;

        Found(int start, int end, String text) {
            this.start = start;
            this.end = end;
            this.text = text;
        }
    }

    /** Balanced {...} or [...] substrings that look like JSON (contain ':' or are arrays). */
    static List<Found> findJsonBlocks(String text, int maxBlocks) {
        List<Found> out = new ArrayList<Found>();
        if (text == null) {
            return out;
        }
        int i = 0;
        while (i < text.length() && out.size() < maxBlocks) {
            char c = text.charAt(i);
            if (c == '{' || c == '[') {
                int end = balancedEnd(text, i);
                if (end > i) {
                    String candidate = text.substring(i, end);
                    if (candidate.indexOf(':') >= 0 || c == '[') {
                        out.add(new Found(i, end, candidate));
                        i = end;
                        continue;
                    }
                }
            }
            i++;
        }
        return out;
    }

    private static int balancedEnd(String text, int start) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '{' || c == '[') {
                depth++;
            } else if (c == '}' || c == ']') {
                depth--;
                if (depth == 0) {
                    return i + 1;
                }
                if (depth < 0) {
                    return -1;
                }
            }
        }
        return -1;
    }

    /** Indents JSON; returns the input unchanged if it does not look balanced. */
    static String pretty(String json) {
        StringBuilder sb = new StringBuilder(json.length() + 64);
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inString) {
                sb.append(c);
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            switch (c) {
                case '"':
                    inString = true;
                    sb.append(c);
                    break;
                case '{':
                case '[':
                    depth++;
                    sb.append(c);
                    if (!isEmptyPair(json, i)) {
                        newline(sb, depth);
                    }
                    break;
                case '}':
                case ']':
                    depth = Math.max(0, depth - 1);
                    if (!isEmptyPair(json, i - 1)) {
                        newline(sb, depth);
                    }
                    sb.append(c);
                    break;
                case ',':
                    sb.append(c);
                    newline(sb, depth);
                    break;
                case ':':
                    sb.append(": ");
                    break;
                default:
                    if (!Character.isWhitespace(c)) {
                        sb.append(c);
                    }
                    break;
            }
        }
        return sb.toString();
    }

    private static boolean isEmptyPair(String json, int i) {
        if (i < 0 || i + 1 >= json.length()) {
            return false;
        }
        char a = json.charAt(i);
        char b = json.charAt(i + 1);
        return (a == '{' && b == '}') || (a == '[' && b == ']');
    }

    private static void newline(StringBuilder sb, int depth) {
        sb.append('\n');
        for (int i = 0; i < depth; i++) {
            sb.append("  ");
        }
    }

    /**
     * Top-level "key": value pairs of a JSON object. Values are kept compact,
     * truncated for display; nested structures stay as compact JSON text.
     */
    static List<String[]> topLevelPairs(String jsonObject) {
        List<String[]> pairs = new ArrayList<String[]>();
        String s = jsonObject.trim();
        if (!s.startsWith("{") || !s.endsWith("}")) {
            return pairs;
        }
        String inner = s.substring(1, s.length() - 1);
        for (String part : splitTopLevel(inner)) {
            int colon = topLevelColon(part);
            if (colon < 0) {
                continue;
            }
            String key = part.substring(0, colon).trim();
            if (key.startsWith("\"") && key.endsWith("\"") && key.length() >= 2) {
                key = key.substring(1, key.length() - 1);
            }
            String value = part.substring(colon + 1).trim();
            if (value.startsWith("\"") && value.endsWith("\"") && value.length() >= 2) {
                value = value.substring(1, value.length() - 1);
            }
            if (value.length() > 300) {
                value = value.substring(0, 300) + "…";
            }
            pairs.add(new String[]{key, value});
        }
        return pairs;
    }

    private static List<String> splitTopLevel(String inner) {
        List<String> parts = new ArrayList<String>();
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        int start = 0;
        for (int i = 0; i < inner.length(); i++) {
            char c = inner.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '{' || c == '[') {
                depth++;
            } else if (c == '}' || c == ']') {
                depth--;
            } else if (c == ',' && depth == 0) {
                parts.add(inner.substring(start, i));
                start = i + 1;
            }
        }
        if (start < inner.length()) {
            parts.add(inner.substring(start));
        }
        return parts;
    }

    private static int topLevelColon(String part) {
        boolean inString = false;
        boolean escaped = false;
        int depth = 0;
        for (int i = 0; i < part.length(); i++) {
            char c = part.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '{' || c == '[') {
                depth++;
            } else if (c == '}' || c == ']') {
                depth--;
            } else if (c == ':' && depth == 0) {
                return i;
            }
        }
        return -1;
    }
}

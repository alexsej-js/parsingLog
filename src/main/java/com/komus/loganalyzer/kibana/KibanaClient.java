package com.komus.loganalyzer.kibana;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.komus.loganalyzer.config.KibanaConfig;
import okhttp3.Credentials;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Server-side Kibana search for an OMS order number via the Kibana console
 * proxy ({@code POST /api/console/proxy?path=imk-integration*&#47;_search&amp;method=POST}),
 * the same endpoint the Kibana Console UI uses: it needs only Kibana Basic
 * Auth plus the {@code kbn-xsrf} header and works on stock Kibana without
 * extra plugins. The order number is validated as digits-only by callers,
 * so it can be embedded into the query safely.
 */
public final class KibanaClient {

    public static final int MAX_HITS = 100;
    static final String INDEX_PATTERN = "imk-integration*";

    /** Human-readable failure (already safe to show in the UI; never contains secrets). */
    public static final class KibanaException extends Exception {
        public KibanaException(String message) { super(message); }
    }

    private final KibanaConfig config;
    private final OkHttpClient httpClient;
    private final ObjectMapper mapper = new ObjectMapper();

    public KibanaClient(KibanaConfig config) {
        this.config = config;
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build();
    }

    KibanaClient(KibanaConfig config, OkHttpClient httpClient) {
        this.config = config;
        this.httpClient = httpClient;
    }

    /**
     * Searches the order number in {@code xml.specificationNumber} and the raw
     * {@code original} text. No time filter on purpose: an OMS order number is
     * unique, and the Discover {@code now-1h} window would silently hide older
     * orders. Sorted by {@code @timestamp} desc, at most {@link #MAX_HITS} hits.
     */
    public List<OmsHit> searchOrder(String orderNumber) throws KibanaException {
        if (!config.isComplete()) {
            throw new KibanaException(config.missingMessage());
        }
        String url = config.getUrl() + "/api/console/proxy?path="
                + INDEX_PATTERN + "/_search&method=POST";
        Request request = new Request.Builder()
                .url(url)
                .addHeader("Authorization", Credentials.basic(config.getUsername(), config.getPassword()))
                .addHeader("kbn-xsrf", "true")
                .addHeader("Content-Type", "application/json")
                .post(RequestBody.create(buildQueryJson(orderNumber),
                        okhttp3.MediaType.parse("application/json")))
                .build();
        Response response;
        try {
            response = httpClient.newCall(request).execute();
        } catch (IOException e) {
            throw new KibanaException("Kibana недоступна (" + config.getUrl() + "): "
                    + "не удалось соединиться. Проверьте сеть и kibana.url в config.properties.");
        }
        try {
            String body = response.body() == null ? "" : response.body().string();
            if (response.code() == 401 || response.code() == 403) {
                throw new KibanaException("Kibana отклонила вход (" + response.code()
                        + "). Проверьте kibana.username и kibana.password в config.properties.");
            }
            if (!response.isSuccessful()) {
                throw new KibanaException("Kibana вернула HTTP " + response.code()
                        + ". Поиск не выполнен; попробуйте позже.");
            }
            return parseHits(body);
        } catch (IOException e) {
            throw new KibanaException("Не удалось прочитать ответ Kibana. Попробуйте позже.");
        } finally {
            response.close();
        }
    }

    String buildQueryJson(String orderNumber) {
        ObjectNode root = mapper.createObjectNode();
        root.put("size", MAX_HITS);
        ArrayNode sort = root.putArray("sort");
        sort.addObject().putObject("@timestamp").put("order", "desc");
        ObjectNode queryString = root.putObject("query").putObject("query_string");
        queryString.put("query", orderNumber);
        ArrayNode fields = queryString.putArray("fields");
        fields.add("xml.specificationNumber");
        fields.add("original");
        try {
            return mapper.writeValueAsString(root);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    List<OmsHit> parseHits(String responseJson) throws KibanaException {
        JsonNode hits;
        try {
            hits = mapper.readTree(responseJson).path("hits").path("hits");
        } catch (IOException e) {
            throw new KibanaException("Kibana вернула ответ не в формате JSON. Поиск не выполнен.");
        }
        List<OmsHit> out = new ArrayList<OmsHit>();
        if (!hits.isArray()) {
            return out;
        }
        for (JsonNode hit : hits) {
            JsonNode src = hit.path("_source");
            if (src.isMissingNode() || src.size() == 0) {
                src = fieldsAsSource(hit.path("fields"));
            }
            out.add(new OmsHit(
                    textValue(field(src, "@timestamp", null)),
                    specificationNumber(src),
                    textValue(firstNonEmpty(field(src, "sourceSystem", null),
                            recursiveFind(src, "sourceSystem"))),
                    textValue(firstNonEmpty(field(src, "original", null),
                            recursiveFind(src, "original"))),
                    src.toString()));
        }
        return out;
    }

    private static JsonNode fieldsAsSource(JsonNode fields) {
        // hits.fields: {"xml.specificationNumber": ["5008..."], ...} — flatten first values.
        com.fasterxml.jackson.databind.node.ObjectNode node =
                new ObjectMapper().createObjectNode();
        if (fields != null && fields.isObject()) {
            java.util.Iterator<java.util.Map.Entry<String, JsonNode>> it = fields.fields();
            while (it.hasNext()) {
                java.util.Map.Entry<String, JsonNode> e = it.next();
                if (e.getValue().isArray() && e.getValue().size() > 0) {
                    node.set(e.getKey(), e.getValue().get(0));
                }
            }
        }
        return node;
    }

    /**
     * Priority: exact xml.specificationNumber (flat or nested) → recursive
     * specificationNumber key at any depth → <specificationNumber> tag inside
     * XML strings / original / any string field of the document.
     */
    private static String specificationNumber(JsonNode src) {
        String exact = textValue(field(src, "xml.specificationNumber", "specificationNumber"));
        if (!exact.isEmpty()) {
            return exact;
        }
        String deep = textValue(recursiveFind(src, "specificationNumber"));
        if (!deep.isEmpty()) {
            return deep;
        }
        return tagInStrings(src);
    }

    private static final java.util.regex.Pattern SPEC_TAG = java.util.regex.Pattern.compile(
            "(?i)<(?:[A-Za-z_][\\w.-]*:)?specificationNumber[^>]*>([^<]+)</");

    private static String tagInStrings(JsonNode node) {
        if (node == null || node.isNull()) {
            return "";
        }
        if (node.isTextual()) {
            java.util.regex.Matcher m = SPEC_TAG.matcher(node.asText());
            return m.find() ? m.group(1).trim() : "";
        }
        if (node.isObject()) {
            java.util.Iterator<JsonNode> it = node.elements();
            while (it.hasNext()) {
                String found = tagInStrings(it.next());
                if (!found.isEmpty()) {
                    return found;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode item : node) {
                String found = tagInStrings(item);
                if (!found.isEmpty()) {
                    return found;
                }
            }
        }
        return "";
    }

    /** First node with the given key at any depth (objects and arrays), or null. */
    private static JsonNode recursiveFind(JsonNode node, String key) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isObject()) {
            JsonNode direct = node.get(key);
            if (direct != null && !direct.isNull()) {
                return direct;
            }
            java.util.Iterator<JsonNode> it = node.elements();
            while (it.hasNext()) {
                JsonNode found = recursiveFind(it.next(), key);
                if (found != null) {
                    return found;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode item : node) {
                JsonNode found = recursiveFind(item, key);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static JsonNode firstNonEmpty(JsonNode a, JsonNode b) {
        if (a != null && !a.isNull() && !textValue(a).isEmpty()) {
            return a;
        }
        return b;
    }

    private static String textValue(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return "";
        }
        return node.isTextual() ? node.asText() : node.asText("");
    }

    /** Flat dotted key first ("xml.specificationNumber"), then nested ("xml" → child). */
    private static JsonNode field(JsonNode src, String dotted, String nestedChild) {
        JsonNode flat = src.get(dotted);
        if (flat != null && !flat.isNull()) {
            return flat;
        }
        if (nestedChild != null) {
            int dot = dotted.indexOf('.');
            JsonNode nested = src.path(dotted.substring(0, dot)).path(nestedChild);
            if (!nested.isMissingNode() && !nested.isNull()) {
                return nested;
            }
        }
        return null;
    }
}

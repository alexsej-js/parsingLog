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
            out.add(new OmsHit(
                    field(src, "@timestamp", null),
                    field(src, "xml.specificationNumber", "specificationNumber"),
                    field(src, "sourceSystem", null),
                    field(src, "original", null),
                    src.toString()));
        }
        return out;
    }

    /** Flat dotted key first ("xml.specificationNumber"), then nested ("xml" → child). */
    private static String field(JsonNode src, String dotted, String nestedChild) {
        JsonNode flat = src.get(dotted);
        if (flat != null && !flat.isNull()) {
            return flat.asText();
        }
        if (nestedChild != null) {
            int dot = dotted.indexOf('.');
            JsonNode nested = src.path(dotted.substring(0, dot)).path(nestedChild);
            if (!nested.isMissingNode() && !nested.isNull()) {
                return nested.asText();
            }
        }
        return "";
    }
}

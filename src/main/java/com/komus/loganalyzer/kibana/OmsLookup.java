package com.komus.loganalyzer.kibana;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Stored OMS lookup outcome for one session: either hits or a human error. */
public final class OmsLookup {

    private final String orderNumber;
    private final List<OmsHit> hits;
    private final String error;

    private OmsLookup(String orderNumber, List<OmsHit> hits, String error) {
        this.orderNumber = orderNumber == null ? "" : orderNumber;
        this.hits = hits == null ? Collections.<OmsHit>emptyList()
                : Collections.unmodifiableList(new ArrayList<OmsHit>(hits));
        this.error = error;
    }

    public static OmsLookup found(String orderNumber, List<OmsHit> hits) {
        return new OmsLookup(orderNumber, hits, null);
    }

    public static OmsLookup failed(String orderNumber, String error) {
        return new OmsLookup(orderNumber, null, error);
    }

    public String getOrderNumber() { return orderNumber; }
    public List<OmsHit> getHits() { return hits; }
    public String getError() { return error; }
    public boolean hasError() { return error != null && !error.isEmpty(); }
}

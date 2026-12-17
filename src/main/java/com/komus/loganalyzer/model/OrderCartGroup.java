package com.komus.loganalyzer.model;

import com.komus.loganalyzer.reference.ErrorCodeMatch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * All order/cart log lines for one entity (primary ID), newest first.
 * A group with cart lines but no order lines is a cart that, within this
 * log fragment, never became an order ("не дошла до заказа"). This is an
 * ID-based heuristic over the analyzed fragment only: the order may have
 * been created outside the fragment or under a different number.
 */
public final class OrderCartGroup {

    private final String id;
    private final List<OrderCartLogEntry> entries;
    private final boolean hasOrder;
    private final boolean hasCart;
    private final List<ErrorCodeMatch> codeMatches;

    private OrderCartGroup(String id, List<OrderCartLogEntry> entries) {
        this.id = id;
        this.entries = Collections.unmodifiableList(new ArrayList<OrderCartLogEntry>(entries));
        boolean order = false;
        boolean cart = false;
        Map<Integer, ErrorCodeMatch> byCode = new LinkedHashMap<Integer, ErrorCodeMatch>();
        for (OrderCartLogEntry e : entries) {
            if (e.getKind() == OrderCartKind.ORDER || e.getKind() == OrderCartKind.ORDER_AND_CART) {
                order = true;
            }
            if (e.getKind() == OrderCartKind.CART || e.getKind() == OrderCartKind.ORDER_AND_CART) {
                cart = true;
            }
            for (ErrorCodeMatch m : e.getCodeMatches()) {
                if (!byCode.containsKey(Integer.valueOf(m.getCode()))) {
                    byCode.put(Integer.valueOf(m.getCode()), m);
                }
            }
        }
        this.hasOrder = order;
        this.hasCart = cart;
        this.codeMatches = Collections.unmodifiableList(
                new ArrayList<ErrorCodeMatch>(byCode.values()));
    }

    /** Groups entries by primary ID, preserving the incoming (newest-first) order. */
    public static List<OrderCartGroup> group(List<OrderCartLogEntry> entries) {
        Map<String, List<OrderCartLogEntry>> byId = new LinkedHashMap<String, List<OrderCartLogEntry>>();
        List<OrderCartLogEntry> withoutId = new ArrayList<OrderCartLogEntry>();
        if (entries != null) {
            for (OrderCartLogEntry e : entries) {
                String primaryId = e.getPrimaryId();
                if (primaryId == null) {
                    withoutId.add(e);
                    continue;
                }
                List<OrderCartLogEntry> bucket = byId.get(primaryId);
                if (bucket == null) {
                    bucket = new ArrayList<OrderCartLogEntry>();
                    byId.put(primaryId, bucket);
                }
                bucket.add(e);
            }
        }
        List<OrderCartGroup> out = new ArrayList<OrderCartGroup>();
        for (Map.Entry<String, List<OrderCartLogEntry>> e : byId.entrySet()) {
            out.add(new OrderCartGroup(e.getKey(), e.getValue()));
        }
        if (!withoutId.isEmpty()) {
            out.add(new OrderCartGroup(null, withoutId));
        }
        return out;
    }

    public String getId() { return id; }
    public List<OrderCartLogEntry> getEntries() { return entries; }
    public boolean hasOrder() { return hasOrder; }
    public boolean hasCart() { return hasCart; }
    public List<ErrorCodeMatch> getCodeMatches() { return codeMatches; }

    /** Cart lines exist for this ID but no order lines (within this log fragment). */
    public boolean isCartWithoutOrder() { return hasCart && !hasOrder; }
}

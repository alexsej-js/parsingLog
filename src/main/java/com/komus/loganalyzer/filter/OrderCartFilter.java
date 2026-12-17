package com.komus.loganalyzer.filter;

import com.komus.loganalyzer.model.LogEntry;
import com.komus.loganalyzer.model.OrderCartKind;
import com.komus.loganalyzer.model.OrderCartLogEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds log lines related to Hybris orders and carts (e.g. IDs like 204961996).
 */
public final class OrderCartFilter {

    /** orderId=204961996, cartCode: 204969372, etc. */
    private static final Pattern EXPLICIT_ID = Pattern.compile(
            "(?i)(order(?:Id|Code|No|Number)?|cart(?:Id|Code|No|Number)?)"
                    + "\\s*[=:]\\s*(\\d{6,12})"
    );

    /** Komus-style 9-digit order/cart codes: 204961996 */
    private static final Pattern KOMUS_NINE_DIGIT_ID = Pattern.compile("\\b(20\\d{7})\\b");

    /**
     * Trailing/contextual mention: a number right next to an order/cart word
     * ("for order 2123098955", "for Cart 2123098955", "cart #: 2123098955",
     * "in cart(2123098955):", "Order with code: 2123098955"). The gap may not
     * cross other digits, so unrelated long numbers elsewhere in the line
     * (payloads, PKs) are never taken as IDs.
     */
    private static final Pattern CONTEXTUAL_ID = Pattern.compile(
            "(?i)\\b(?:order|cart)\\b[^0-9]{0,24}?(\\d{6,12})\\b"
    );

    private static final Pattern ORDER_KEYWORD = Pattern.compile(
            "(?i)\\border\\b|ordermodel|abstractorder|placeorder|orderindex|orderuser|"
                    + "orderfacade|ordercontroller|orderservice|checkoutorder|"
                    + "createorder|updateorder|deleteorder|komusorder|"
                    + "заказ|оформлени[ея]\\s+заказ"
    );

    private static final Pattern CART_KEYWORD = Pattern.compile(
            "(?i)\\bcart\\b|cartmodel|cartfacade|cartcontroller|cartservice|"
                    + "addtocart|removefromcart|basket|"
                    + "корзин|добавлени[ея]\\s+в\\s+корзин"
    );

    /**
     * Returns all order/cart related lines from the full log, newest first.
     */
    public List<OrderCartLogEntry> findOrderCartLogs(List<LogEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return Collections.emptyList();
        }

        List<OrderCartLogEntry> result = new ArrayList<OrderCartLogEntry>();
        for (LogEntry entry : entries) {
            String text = lineText(entry);
            if (!isOrderCartRelated(text)) {
                continue;
            }
            List<String> ids = extractIds(text);
            OrderCartKind kind = classify(text);
            // Codes are decoded only for lines already selected as order/cart:
            // a bare code never makes a line order-related by itself.
            result.add(new OrderCartLogEntry(entry, kind, ids,
                    com.komus.loganalyzer.reference.OrderErrorCodes.defaults().findIn(text)));
        }

        result.sort(new Comparator<OrderCartLogEntry>() {
            @Override
            public int compare(OrderCartLogEntry a, OrderCartLogEntry b) {
                return Integer.compare(b.getEntry().getIndex(), a.getEntry().getIndex());
            }
        });
        return result;
    }

    boolean isOrderCartRelated(String text) {
        if (text == null || text.trim().isEmpty()) {
            return false;
        }
        boolean orderCtx = ORDER_KEYWORD.matcher(text).find();
        boolean cartCtx = CART_KEYWORD.matcher(text).find();
        if (orderCtx || cartCtx) {
            return true;
        }
        if (EXPLICIT_ID.matcher(text).find()) {
            return true;
        }
        // 9-digit Komus code on its own line is often an order/cart reference
        return KOMUS_NINE_DIGIT_ID.matcher(text).find();
    }

    OrderCartKind classify(String text) {
        boolean orderCtx = ORDER_KEYWORD.matcher(text).find();
        boolean cartCtx = CART_KEYWORD.matcher(text).find();
        if (orderCtx && cartCtx) {
            return OrderCartKind.ORDER_AND_CART;
        }
        if (orderCtx) {
            return OrderCartKind.ORDER;
        }
        if (cartCtx) {
            return OrderCartKind.CART;
        }
        Matcher explicit = EXPLICIT_ID.matcher(text);
        boolean sawOrder = false;
        boolean sawCart = false;
        while (explicit.find()) {
            String field = explicit.group(1).toLowerCase(Locale.ROOT);
            if (field.startsWith("order")) {
                sawOrder = true;
            } else if (field.startsWith("cart")) {
                sawCart = true;
            }
        }
        if (sawOrder && sawCart) {
            return OrderCartKind.ORDER_AND_CART;
        }
        if (sawOrder) {
            return OrderCartKind.ORDER;
        }
        if (sawCart) {
            return OrderCartKind.CART;
        }
        return OrderCartKind.UNSPECIFIED;
    }

    List<String> extractIds(String text) {
        Set<String> ids = new LinkedHashSet<String>();

        Matcher explicit = EXPLICIT_ID.matcher(text);
        while (explicit.find()) {
            ids.add(explicit.group(2));
        }

        Matcher contextual = CONTEXTUAL_ID.matcher(text);
        while (contextual.find()) {
            ids.add(contextual.group(1));
        }

        Matcher nineDigit = KOMUS_NINE_DIGIT_ID.matcher(text);
        while (nineDigit.find()) {
            ids.add(nineDigit.group(1));
        }

        return new ArrayList<String>(ids);
    }

    private static String lineText(LogEntry entry) {
        StringBuilder sb = new StringBuilder();
        if (entry.getLogger() != null && !entry.getLogger().isEmpty()) {
            sb.append(entry.getLogger()).append(' ');
        }
        if (entry.getMessage() != null) {
            sb.append(entry.getMessage());
        }
        return sb.toString();
    }
}

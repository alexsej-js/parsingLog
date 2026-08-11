package com.komus.loganalyzer.model;

/**
 * Order vs cart classification for a log line.
 */
public enum OrderCartKind {
    ORDER,
    CART,
    ORDER_AND_CART,
    UNSPECIFIED
}

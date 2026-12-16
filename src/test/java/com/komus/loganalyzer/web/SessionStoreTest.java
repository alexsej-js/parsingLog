package com.komus.loganalyzer.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class SessionStoreTest {

    @Test
    void logoutClearsCredentialsAndResult() {
        SessionStore store = new SessionStore();
        SessionStore.Session s = store.create("alice", "topsecret");
        assertNotNull(store.getValid(s.getId()));
        store.remove(s.getId());
        assertNull(store.getValid(s.getId()));
        assertNull(s.getPassword());
        assertNull(s.getUsername());
        assertEquals(0, store.size());
    }

    @Test
    void expiredSessionsArePurged() {
        SessionStore store = new SessionStore(1000L);
        SessionStore.Session s = store.create("bob", "pw");
        store.purgeExpired(s.getLastAccessMillis() + 2000L);
        assertEquals(0, store.size());
        assertNull(s.getPassword());
    }

    @Test
    void sessionIdsAreUnpredictableAndUnique() {
        SessionStore store = new SessionStore();
        String a = store.create("u", "p").getId();
        String b = store.create("u", "p").getId();
        assertNotNull(a);
        assertEquals(43, a.length());
        org.junit.jupiter.api.Assertions.assertNotEquals(a, b);
    }
}

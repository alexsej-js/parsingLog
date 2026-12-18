package com.komus.loganalyzer.web;

import com.komus.loganalyzer.service.LogAnalysisResult;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory sessions only: the last result lives in RAM, never on disk.
 * HAC credentials are server-side config and are never stored in sessions.
 * Entries expire after TTL of inactivity; logout removes them.
 */
public final class SessionStore {

    public static final long DEFAULT_TTL_MILLIS = 30L * 60L * 1000L;

    private final Map<String, Session> sessions = new ConcurrentHashMap<String, Session>();
    private final long ttlMillis;
    private final SecureRandom random = new SecureRandom();

    public SessionStore() {
        this(DEFAULT_TTL_MILLIS);
    }

    public SessionStore(long ttlMillis) {
        this.ttlMillis = ttlMillis;
    }

    public Session create() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String id = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Session session = new Session(id, System.currentTimeMillis());
        sessions.put(id, session);
        return session;
    }

    /** Returns the live session (touching its TTL) or null if absent/expired. */
    public Session getValid(String id) {
        if (id == null) {
            return null;
        }
        purgeExpired(System.currentTimeMillis());
        Session s = sessions.get(id);
        if (s != null) {
            s.touch(System.currentTimeMillis());
        }
        return s;
    }

    public void remove(String id) {
        if (id == null) {
            return;
        }
        Session s = sessions.remove(id);
        if (s != null) {
            s.clear();
        }
    }

    public int size() {
        return sessions.size();
    }

    public void purgeExpired(long nowMillis) {
        Iterator<Map.Entry<String, Session>> it = sessions.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Session> e = it.next();
            if (nowMillis - e.getValue().getLastAccessMillis() > ttlMillis) {
                e.getValue().clear();
                it.remove();
            }
        }
    }

    public void clearAll() {
        for (Session s : sessions.values()) {
            s.clear();
        }
        sessions.clear();
    }

    public static final class Session {
        private final String id;
        private volatile LogAnalysisResult lastResult;
        private volatile String reportFileName;
        private volatile com.komus.loganalyzer.kibana.OmsLookup omsLookup;
        private volatile long lastAccessMillis;

        Session(String id, long nowMillis) {
            this.id = id;
            this.lastAccessMillis = nowMillis;
        }

        public String getId() { return id; }
        public LogAnalysisResult getLastResult() { return lastResult; }
        public com.komus.loganalyzer.kibana.OmsLookup getOmsLookup() { return omsLookup; }
        public void setOmsLookup(com.komus.loganalyzer.kibana.OmsLookup lookup) { this.omsLookup = lookup; }
        public String getReportFileName() { return reportFileName; }
        public long getLastAccessMillis() { return lastAccessMillis; }

        public void setLastResult(LogAnalysisResult result, String reportFileName) {
            this.lastResult = result;
            this.reportFileName = reportFileName;
        }

        void touch(long nowMillis) {
            this.lastAccessMillis = nowMillis;
        }

        void clear() {
            this.omsLookup = null;
            this.lastResult = null;
            this.reportFileName = null;
        }
    }
}

package com.komus.loganalyzer.web;

import com.komus.loganalyzer.service.LogAnalysisResult;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory sessions only: credentials and the last result live in RAM,
 * never on disk. Entries expire after TTL of inactivity; logout removes them.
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

    public Session create(String username, String password) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String id = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Session session = new Session(id, username, password, System.currentTimeMillis());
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
        private volatile String username;
        private volatile String password;
        private volatile LogAnalysisResult lastResult;
        private volatile String reportFileName;
        private volatile long lastAccessMillis;

        Session(String id, String username, String password, long nowMillis) {
            this.id = id;
            this.username = username;
            this.password = password;
            this.lastAccessMillis = nowMillis;
        }

        public String getId() { return id; }
        public String getUsername() { return username; }
        public String getPassword() { return password; }
        public LogAnalysisResult getLastResult() { return lastResult; }
        public String getReportFileName() { return reportFileName; }
        public long getLastAccessMillis() { return lastAccessMillis; }

        public void setCredentials(String username, String password) {
            this.username = username;
            this.password = password;
        }

        public void setLastResult(LogAnalysisResult result, String reportFileName) {
            this.lastResult = result;
            this.reportFileName = reportFileName;
        }

        void touch(long nowMillis) {
            this.lastAccessMillis = nowMillis;
        }

        void clear() {
            this.password = null;
            this.username = null;
            this.lastResult = null;
            this.reportFileName = null;
        }
    }
}

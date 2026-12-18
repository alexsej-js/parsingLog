package com.komus.loganalyzer.config;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KibanaConfigTest {

    @Test
    void defaultsUrlAndReadsFileCredentials() {
        Properties file = new Properties();
        file.setProperty("kibana.username", "fileUser");
        file.setProperty("kibana.password", "filePass");
        KibanaConfig c = KibanaConfig.from(new Properties(),
                Collections.<String, String>emptyMap(), file);
        assertEquals("https://kibana-vk.monitoring.komus.net", c.getUrl());
        assertEquals("fileUser", c.getUsername());
        assertTrue(c.isComplete());
    }

    @Test
    void environmentOverridesFile() {
        Properties file = new Properties();
        file.setProperty("kibana.url", "https://file.example");
        file.setProperty("kibana.username", "fileUser");
        file.setProperty("kibana.password", "filePass");
        Map<String, String> env = new HashMap<String, String>();
        env.put("KIBANA_URL", "https://env.example/");
        env.put("KIBANA_USERNAME", "envUser");
        env.put("KIBANA_PASSWORD", "envPass");
        KibanaConfig c = KibanaConfig.from(new Properties(), env, file);
        assertEquals("https://env.example", c.getUrl());
        assertEquals("envUser", c.getUsername());
        assertEquals("envPass", c.getPassword());
    }

    @Test
    void missingCredentialsMessageNamesConfigAndEnv() {
        KibanaConfig c = KibanaConfig.from(new Properties(),
                Collections.<String, String>emptyMap(), new Properties());
        assertFalse(c.isComplete());
        assertTrue(c.missingMessage().contains("config.properties"));
        assertTrue(c.missingMessage().contains("KIBANA_USERNAME"));
    }
}

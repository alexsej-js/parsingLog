package com.komus.loganalyzer.config;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HacCredentialsTest {

    private static Properties props(String user, String pass) {
        Properties p = new Properties();
        if (user != null) { p.setProperty("hac.username", user); }
        if (pass != null) { p.setProperty("hac.password", pass); }
        return p;
    }

    @Test
    void readsCredentialsFromConfigFileProperties() {
        HacCredentials c = HacCredentials.from(new Properties(),
                Collections.<String, String>emptyMap(), props("fileUser", "filePass"));
        assertTrue(c.isComplete());
        assertEquals("fileUser", c.getUsername());
        assertEquals("filePass", c.getPassword());
    }

    @Test
    void environmentOverridesConfigFile() {
        Map<String, String> env = new HashMap<String, String>();
        env.put("HAC_USERNAME", "envUser");
        env.put("HAC_PASSWORD", "envPass");
        HacCredentials c = HacCredentials.from(new Properties(), env, props("fileUser", "filePass"));
        assertEquals("envUser", c.getUsername());
        assertEquals("envPass", c.getPassword());
    }

    @Test
    void missingCredentialsGiveHumanMessageWithoutSecrets() {
        HacCredentials c = HacCredentials.from(new Properties(),
                Collections.<String, String>emptyMap(), new Properties());
        assertFalse(c.isComplete());
        assertTrue(c.missingMessage().contains("config.properties"));
        assertTrue(c.missingMessage().contains("config.properties.example"));
        assertTrue(c.missingMessage().contains("HAC_USERNAME"));
    }

    @Test
    void localConfigFileIsGitignoredAndTemplateHasNoSecrets() throws Exception {
        String gitignore = new String(Files.readAllBytes(Paths.get(".gitignore")), StandardCharsets.UTF_8);
        boolean covered = false;
        for (String line : gitignore.split("\n")) {
            if (line.trim().equals("config.properties")) {
                covered = true;
            }
        }
        assertTrue(covered, ".gitignore must cover the local config.properties");
        String example = new String(Files.readAllBytes(Paths.get("config.properties.example")), StandardCharsets.UTF_8);
        assertTrue(example.contains("hac.username="));
        assertFalse(example.matches("(?s).*hac\\.password=\\S+.*"));
    }
}

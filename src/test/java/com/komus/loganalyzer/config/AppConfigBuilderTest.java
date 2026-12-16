package com.komus.loganalyzer.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AppConfigBuilderTest {

    @Test
    void buildsConfigProgrammaticallyWithoutCliOrFile() {
        AppConfig c = AppConfig.builder()
                .standCode("1.0")
                .hacUrl(StandCatalog.defaults().resolveHacUrl("1.0"))
                .username("alice").password("pw").tailLines(5000).logDate("20260804")
                .build();
        c.validate();
        assertEquals("1.0", c.getStandCode());
        assertEquals(5000, c.getTailLines());
        assertFalse(c.isInsecureSsl());
    }

    @Test
    void validateRejectsBlankPasswordAndBadTail() {
        AppConfig bad = AppConfig.builder()
                .hacUrl("https://example/hac/console/scripting/execute")
                .username("alice").password(" ").tailLines(0).logDate("20260804").build();
        assertThrows(IllegalArgumentException.class, bad::validate);
    }
}

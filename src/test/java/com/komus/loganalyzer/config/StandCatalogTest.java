package com.komus.loganalyzer.config;

import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StandCatalogTest {

    @Test
    void defaultCodesMapToHybrisHosts() {
        StandCatalog catalog = StandCatalog.defaults();
        assertEquals(
                "https://u5w-s-hybris1.komus.net:9002/hac/console/scripting/execute",
                catalog.resolveHacUrl("1.0"));
        assertEquals(
                "https://u5w-s-hybris2.komus.net:9002/hac/console/scripting/execute",
                catalog.resolveHacUrl("1.1"));
        assertEquals(
                "https://u5w-s-hybris3.komus.net:9002/hac/console/scripting/execute",
                catalog.resolveHacUrl("1.4"));
        assertEquals(
                "https://s1q-qa-hybris1.komus.net:9002/hac/console/scripting/execute",
                catalog.resolveHacUrl("3.1"));
        assertEquals(
                "https://m2h-qa-hybris1.komus.net:9002/hac/console/scripting/execute",
                catalog.resolveHacUrl("m2h-qa-hybris1"));
        assertEquals(
                "https://m2h-qa-hybris2.komus.net:9002/hac/console/scripting/execute",
                catalog.resolveHacUrl("m2h-qa-hybris2"));
        assertTrue(catalog.contains("m2h-qa-hybris1"));
        assertTrue(catalog.contains("m2h-qa-hybris2"));
        assertEquals(9, catalog.asMap().size());
    }

    @Test
    void loadsStandsFromProperties() {
        Properties props = new Properties();
        props.setProperty("stand.2.0", "https://example.komus.net:9002/");
        StandCatalog catalog = StandCatalog.fromProperties(props);
        assertEquals(
                "https://example.komus.net:9002/hac/console/scripting/execute",
                catalog.resolveHacUrl("2.0"));
    }

    @Test
    void rejectsUnknownCode() {
        StandCatalog catalog = StandCatalog.defaults();
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> catalog.resolveHacUrl("9.9"));
        assertTrue(ex.getMessage().contains("Unknown stand code"));
    }

    @Test
    void toHacUrlKeepsFullPath() {
        String full = "https://host/hac/console/scripting/execute";
        assertEquals(full, StandCatalog.toHacUrl(full));
    }
}

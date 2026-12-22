package com.komus.loganalyzer.config;

import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        assertEquals(17, catalog.asMap().size());
    }

    @Test
    void stageHasFourNodesAndTeamNamesLead() {
        StandCatalog catalog = StandCatalog.defaults();
        assertEquals(java.util.Arrays.asList(
                "https://u5w-s-hybris1.komus.net:9002/hac/console/scripting/execute",
                "https://u5w-s-hybris2.komus.net:9002/hac/console/scripting/execute",
                "https://u5w-s-hybris3.komus.net:9002/hac/console/scripting/execute",
                "https://u5w-s-hybris4.komus.net:9002/hac/console/scripting/execute"),
                catalog.resolveHacUrls("1.0"));
        assertEquals("Stage", catalog.displayName("1.0"));
        assertEquals("Stage2", catalog.displayName("f1o-s-hybris1"));
        assertEquals("VIP", catalog.displayName("m2h-qa-hybris1"));
        assertEquals("VIP · нода 2", catalog.displayName("m2h-qa-hybris2"));
        assertEquals("Корзина и чекаут", catalog.displayName("3.1"));
        assertEquals("Корзина и чекаут · нода 2", catalog.displayName("3.2"));
        assertEquals("СПК qa", catalog.displayName("f9n-qa-hybris1"));
        assertEquals("СПК qa · нода 2", catalog.displayName("f9n-qa-hybris2"));
        assertEquals("СПК dev", catalog.displayName("f9n-dev-hybris1"));
        assertEquals("СПК dev · нода 2", catalog.displayName("f9n-dev-hybris2"));
        assertEquals("https://f9n-qa-hybris1.komus.net:9002/hac/console/scripting/execute",
                catalog.resolveHacUrl("f9n-qa-hybris1"));
        assertEquals("https://f9n-qa-hybris2.komus.net:9002/hac/console/scripting/execute",
                catalog.resolveHacUrl("f9n-qa-hybris2"));
        assertEquals("https://f9n-dev-hybris1.komus.net:9002/hac/console/scripting/execute",
                catalog.resolveHacUrl("f9n-dev-hybris1"));
        assertEquals("https://f9n-dev-hybris2.komus.net:9002/hac/console/scripting/execute",
                catalog.resolveHacUrl("f9n-dev-hybris2"));
        // СПК stands are single-node entries (gluing is Stage-only for now).
        assertEquals(1, catalog.resolveHacUrls("f9n-qa-hybris1").size());
        assertEquals(1, catalog.resolveHacUrls("f9n-dev-hybris2").size());
        assertEquals("777", catalog.displayName("2.1"));
        assertEquals(java.util.Arrays.asList(
                "https://f1o-s-hybris1.komus.net:9002/hac/console/scripting/execute",
                "https://f1o-s-hybris2.komus.net:9002/hac/console/scripting/execute",
                "https://f1o-s-hybris3.komus.net:9002/hac/console/scripting/execute",
                "https://f1o-s-hybris4.komus.net:9002/hac/console/scripting/execute"),
                catalog.resolveHacUrls("f1o-s-hybris1"));
        assertEquals("Stage2 · нода 2", catalog.displayName("f1o-s-hybris2"));
        assertEquals("Stage2 · нода 3", catalog.displayName("f1o-s-hybris3"));
        assertEquals("Stage2 · нода 4", catalog.displayName("f1o-s-hybris4"));
        assertEquals(1, catalog.resolveHacUrls("f1o-s-hybris2").size());
        assertEquals(1, catalog.resolveHacUrls("f1o-s-hybris3").size());
        assertEquals(1, catalog.resolveHacUrls("f1o-s-hybris4").size());
        assertEquals(1, catalog.resolveHacUrls("2.1").size());
        assertEquals(1, catalog.resolveHacUrls("3.1").size());
        assertEquals(1, catalog.resolveHacUrls("3.2").size());
        // No s1q-dev stand exists (user correction: it is s1q-qa).
        assertFalse(catalog.contains("s1q-dev-hybris1"));
        // Single Stage nodes remain selectable under their old codes.
        assertEquals("Stage · нода 2", catalog.displayName("1.1"));
        assertEquals("Stage · нода 3", catalog.displayName("1.4"));
        assertEquals("Stage · нода 4", catalog.displayName("1.3"));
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

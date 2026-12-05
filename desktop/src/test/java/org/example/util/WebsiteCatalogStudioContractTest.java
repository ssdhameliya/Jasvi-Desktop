package org.example.util;

import org.example.config.ConfigManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class WebsiteCatalogStudioContractTest {

    @AfterEach
    void cleanupRuntimeUrl() {
        ConfigManager.clearRuntimeApiBaseUrl();
    }

    @Test
    void resolvesUatProdAndLocalEnvironmentTargetsDeterministically() {
        ConfigManager.applyRuntimeApiBaseUrl("https://api-uat.jasviindustries.in");
        assertEquals("https://web-uat.jasviindustries.in/index.html", WebsiteCatalogStudioDialog.resolvePublicPreviewUrl());
        assertTrue(WebsiteCatalogStudioDialog.describeTargetEnvironment().contains("UAT Cloud"));

        ConfigManager.applyRuntimeApiBaseUrl("https://api.jasviindustries.in");
        assertEquals("https://jasviindustries.in/index.html", WebsiteCatalogStudioDialog.resolvePublicPreviewUrl());
        assertTrue(WebsiteCatalogStudioDialog.describeTargetEnvironment().contains("PROD Cloud"));

        ConfigManager.applyRuntimeApiBaseUrl("http://127.0.0.1:58080");
        assertTrue(WebsiteCatalogStudioDialog.describeTargetEnvironment().contains("Local Dev"));
    }

    @Test
    void studioExposesFourTabsItemMasterEntryAndZeroInlineColorLeaks() throws Exception {
        String studioSrc = Files.readString(Path.of("src/main/java/org/example/util/WebsiteCatalogStudioDialog.java"));
        assertTrue(studioSrc.contains("1. Products & Categories"));
        assertTrue(studioSrc.contains("2. Hero 3D Slider"));
        assertTrue(studioSrc.contains("3. Company & Contacts"));
        assertTrue(studioSrc.contains("4. Logo, Identity & Social Links"));
        assertTrue(studioSrc.contains("openItemMasterPicker"));
        assertFalse(studioSrc.matches("(?s).*\\.setStyle\\s*\\([^)]*(?:#[0-9A-Fa-f]{6}|-fx-[a-z-]+-color).*"),
                "WebsiteCatalogStudioDialog must rely on CSS classes instead of inline hex/color styles");

        String itemFxml = Files.readString(Path.of("src/main/resources/fxml/pages/ItemMaster.fxml"));
        assertTrue(itemFxml.contains("fx:id=\"btnWebsiteCatalog\""));
        assertTrue(itemFxml.contains("#openWebsiteCatalog"));
    }
}

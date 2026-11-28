package org.example.server.whatsapp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WahaApiClientLoopbackTest {

    @Test
    void cloudVmSelfEndpointsNormalizeToHttpLoopback() {
        WahaApiClient client = new WahaApiClient();
        assertEquals("http://127.0.0.1:3000", client.normalizeBaseUrl("http://144.24.109.1:3000"));
        assertEquals("http://127.0.0.1:3000", client.normalizeBaseUrl("https://144.24.109.1:3000/"));
        assertEquals("http://127.0.0.1:3000", client.normalizeBaseUrl("144.24.109.1:3000"));
        assertEquals("http://127.0.0.1:3000", client.normalizeBaseUrl("http://130.210.35.1:3000"));
        assertEquals("http://127.0.0.1:3000", client.normalizeBaseUrl("http://api-uat.jasviindustries.in:3000"));
        assertEquals("http://127.0.0.1:3000", client.normalizeBaseUrl("https://api.jasviindustries.in:3000"));
        assertEquals("http://localhost:3000", client.normalizeBaseUrl("http://localhost:3000/"));
        assertEquals("http://localhost:3000", client.normalizeBaseUrl(""));
        assertEquals("http://192.168.1.50:3000", client.normalizeBaseUrl("http://192.168.1.50:3000"));
    }

    @Test
    void disconnectedAndAuthErrorsTriggerCustomMessageMatcher() {
        assertTrue(BusinessWhatsappService.isDisconnectedOrAuthError("WhatsApp engine is offline at http://144.24.109.1:3000"));
        assertTrue(BusinessWhatsappService.isDisconnectedOrAuthError("Connection error: ConnectException"));
        assertTrue(BusinessWhatsappService.isDisconnectedOrAuthError("WhatsApp sender channel is not paired or ready."));
        assertTrue(BusinessWhatsappService.isDisconnectedOrAuthError("WhatsApp authentication failed: HTTP 401"));
        assertTrue(BusinessWhatsappService.isDisconnectedOrAuthError("HTTP 503 unreachable"));
        assertFalse(BusinessWhatsappService.isDisconnectedOrAuthError("Invalid phone number format: 123"));
    }
}

package org.example.server.licensing;

import org.example.server.persistence.JpaNativeRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CompanyCodeAndPendingVisibilityTest {

    @Test
    void resolveOrGenerateCompanyCodeUsesSlugPlusSequenceOrSanitizedOverride() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        when(jdbc.queryForObject(contains("SELECT COALESCE(MAX(id), 0) + 1"), eq(Long.class))).thenReturn(7L);
        when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM licensed_client_registry"), eq(Long.class), anyString())).thenReturn(0L);

        ClientRegistryService service = new ClientRegistryService(jdbc, null, null);

        assertEquals("JASV-007", service.resolveOrGenerateCompanyCode(null, "Jasvi Machinery Pvt Ltd", null));
        assertEquals("MYCO-99", service.resolveOrGenerateCompanyCode(" myco-99! ", "Jasvi Machinery", null));
    }

    @Test
    void recordHeartbeatStoresRelayedPendingRegistrationsVisibilityForLocalNodes() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        when(jdbc.update(contains("pending_registrations_count = ?"), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForList(
                contains("FROM licensed_client_registry WHERE machine_id = ?"),
                eq("ABCD1234EFAB5678"), eq("ABCD1234EFAB5678"), eq("ABCD1234EFAB5678")))
                .thenReturn(List.of(Map.of(
                        "id", 5L,
                        "company_name", "Beta Local Mill",
                        "tier", "GOLD",
                        "status", "ACTIVE",
                        "features", "ALL",
                        "is_purchased", true
                )));

        ClientRegistryService service = new ClientRegistryService(jdbc, null, null);
        Map<String, Object> result = service.recordHeartbeat(
                "ABCD1234EFAB5678",
                "client-v1",
                1,
                "",
                "Beta Local Mill",
                "192.168.1.25",
                List.of(),
                2,
                "#901 ramesh.patel (SALES -> Admin: Ramesh Admin)"
        );

        assertEquals("ACTIVE", result.get("status"));
        verify(jdbc).update(
                contains("pending_registrations_count = ?"),
                eq("client-v1"),
                eq(1),
                eq(2),
                eq("#901 ramesh.patel (SALES -> Admin: Ramesh Admin)"),
                eq("ABCD1234EFAB5678")
        );
    }
}

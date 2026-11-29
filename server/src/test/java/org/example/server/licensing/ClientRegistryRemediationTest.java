package org.example.server.licensing;

import org.example.server.auth.SmtpMailService;
import org.example.server.persistence.JpaNativeRepository;
import org.example.server.security.AuthenticatedUser;
import org.example.server.whatsapp.BusinessWhatsappService;
import org.example.shared.licensing.LicenseHeartbeatSigner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ClientRegistryRemediationTest {
    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void heartbeatSignerVerifiesValidAndRejectsTamperedOrStaleSignatures() {
        long now = Instant.now().getEpochSecond();
        String sig = LicenseHeartbeatSigner.sign("A1B2-C3D4-E5F6-0011", now);
        assertTrue(LicenseHeartbeatSigner.verify("a1b2c3d4e5f60011", Long.toString(now), sig, now));
        assertFalse(LicenseHeartbeatSigner.verify("FFFF-0000-1111-2222", Long.toString(now), sig, now));
        assertFalse(LicenseHeartbeatSigner.verify("a1b2c3d4e5f60011", Long.toString(now - 900), sig, now));
        assertFalse(LicenseHeartbeatSigner.verify("a1b2c3d4e5f60011", Long.toString(now), "tampered", now));
    }

    @Test
    void heartbeatEndpointRejectsUnsignedAnonymousAndAcceptsHmacRelayAndTestRogueAlertRequiresSuperAdmin() {
        LicenseVerifierService verifier = mock(LicenseVerifierService.class);
        ClientRegistryService registry = mock(ClientRegistryService.class);
        when(registry.recordHeartbeat(anyString(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Map.of("status", "ACTIVE"));

        LicensingApiController controller = new LicensingApiController(verifier, registry);
        MockHttpServletRequest unsigned = new MockHttpServletRequest();
        var denied = controller.heartbeat(Map.of("machineId", "A1B2C3D4E5F60011"), unsigned);
        assertEquals(HttpStatus.UNAUTHORIZED, denied.getStatusCode());

        long ts = Instant.now().getEpochSecond();
        MockHttpServletRequest signed = new MockHttpServletRequest();
        signed.addHeader(LicenseHeartbeatSigner.HEADER_TIMESTAMP, Long.toString(ts));
        signed.addHeader(LicenseHeartbeatSigner.HEADER_SIGNATURE, LicenseHeartbeatSigner.sign("A1B2C3D4E5F60011", ts));
        var accepted = controller.heartbeat(Map.of("machineId", "A1B2C3D4E5F60011"), signed);
        assertEquals(HttpStatus.OK, accepted.getStatusCode());

        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(new AuthenticatedUser(5, "staff", "ADMIN"), "", List.of()));
        var rogueDenied = controller.testRogueAlert(new MockHttpServletRequest());
        assertEquals(HttpStatus.FORBIDDEN, rogueDenied.getStatusCode());
    }

    @Test
    void executeOneClickKickScopesSessionDeletionToTargetMachineOnlyAndAllKickUsesIstDate() {
        List<String> executedSql = new ArrayList<>();
        JpaNativeRepository jdbc = new JpaNativeRepository() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("license_revocation_token")) {
                    return List.of(Map.of("token", "tok-1", "machine_id", "A1B2C3D4E5F60011", "company_name", "Client A"));
                }
                return List.of();
            }

            @Override
            public int update(String sql, Object... args) {
                executedSql.add(sql);
                return 1;
            }
        };
        ClientRegistryService service = new ClientRegistryService(jdbc, mock(BusinessWhatsappService.class), mock(SmtpMailService.class));

        service.executeOneClickKick("tok-1", "A1B2-C3D4-E5F6-0011", "10.0.0.5");
        assertTrue(executedSql.stream().noneMatch(s -> s.contains("SELECT id FROM users WHERE role <> 'SUPER_ADMIN'")),
                "1-click kick must NEVER invalidate sessions server-wide without machine scoping");
        assertTrue(executedSql.stream().anyMatch(s -> s.contains("DELETE FROM auth_session") && s.contains("client_user_telemetry")),
                "1-click kick must restrict session invalidation to users observed on target machine");

        executedSql.clear();
        service.kickClientUserSession("A1B2-C3D4-E5F6-0011", "ALL");
        assertTrue(executedSql.stream().anyMatch(s -> s.contains("Asia/Kolkata") && !s.contains("username =")),
                "ALL user kick must terminate all active users on the machine using Asia/Kolkata work_date");
    }

    @Test
    void pendingLeadRejectionBlocksDoubleApproveAndUtrPreservesExistingContact() {
        List<String> executedSql = new ArrayList<>();
        List<Object[]> capturedArgs = new ArrayList<>();
        JpaNativeRepository jdbc = new JpaNativeRepository() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("FROM licensing_registration_lead WHERE id =")) {
                    return List.of(Map.of("id", 5L, "status", "APPROVED", "machine_id", "A1B2C3D4E5F60011"));
                }
                if (sql.contains("FROM licensing_registration_lead WHERE machine_id = ? AND UPPER(status) = 'PENDING'")) {
                    return List.of(Map.of("id", 9L));
                }
                return List.of();
            }

            @Override
            public int update(String sql, Object... args) {
                executedSql.add(sql);
                capturedArgs.add(args);
                return 1;
            }
        };
        ClientRegistryService service = new ClientRegistryService(jdbc, null, null);
        assertThrows(IllegalStateException.class, () -> service.approveLead(5L, "GOLD", 365));

        service.registerLead(Map.of(
                "companyName", "Trisha InfoTech",
                "machineId", "A1B2C3D4E5F60011",
                "requestedTier", "PLATINUM",
                "utrReference", "UTR99887766",
                "notes", "UTR: UTR99887766"
        ));
        assertTrue(executedSql.stream().anyMatch(s -> s.contains("contact_person = COALESCE(?, contact_person)")),
                "UTR update on pending lead must preserve existing contact_person when omitted/placeholder");
    }
}

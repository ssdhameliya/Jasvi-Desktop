package org.example.server.security;

import org.example.server.audit.AuditService;
import org.example.server.auth.SmtpMailService;
import org.example.server.operations.BusinessOperationsService;
import org.example.server.persistence.JpaNativeRepository;
import org.example.server.persistence.entity.UserEntity;
import org.example.server.persistence.repository.UserRepository;
import org.example.server.support.PaymentIntegrityService;
import org.example.server.support.SupportService;
import org.example.server.whatsapp.BusinessWhatsappService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EmergencyActionAndSettingsSecurityTest {
    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void expiredEmergencyActionIsRejected() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        when(jdbc.queryForList(anyString(), any())).thenReturn(List.of(Map.of(
                "id", 10L,
                "user_id", 7,
                "action_type", "UNLOCK",
                "ticket_id", "SEC-EXPIRED",
                "expires_at", Timestamp.from(Instant.now().minusSeconds(60)),
                "used", false
        )));
        EmergencyActionService service = new EmergencyActionService(
                jdbc, mock(UserRepository.class), mock(PasswordEncoder.class),
                mock(SmtpMailService.class), mock(BusinessWhatsappService.class), mock(TokenService.class));

        EmergencyActionService.ExecutionResult res = service.executeEmergencyAction("raw-expired-token");
        assertFalse(res.success());
        assertEquals("Action Link Expired", res.title());
    }

    @Test
    void emergencyResetPasswordRevokesTokensAndEscapesXssInController() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        when(jdbc.queryForList(contains("emergency_security_action"), any())).thenReturn(List.of(Map.of(
                "id", 11L,
                "user_id", 7,
                "action_type", "RESET_PASSWORD",
                "ticket_id", "SEC-RESET",
                "expires_at", Timestamp.from(Instant.now().plusSeconds(3600)),
                "used", false
        )));
        UserEntity admin = new UserEntity();
        admin.setUsername("admin");
        admin.setFullName("Office Admin");
        admin.setEmail("admin@example.com");
        UserRepository users = mock(UserRepository.class);
        when(users.findById(7)).thenReturn(Optional.of(admin));
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.encode(anyString())).thenReturn("encoded-pw");
        TokenService tokens = mock(TokenService.class);

        EmergencyActionService service = new EmergencyActionService(
                jdbc, users, encoder, mock(SmtpMailService.class), mock(BusinessWhatsappService.class), tokens);

        EmergencyActionService.ExecutionResult res = service.executeEmergencyAction("valid-reset-token");
        assertTrue(res.success());
        verify(tokens).revokeUser(7);
        verify(jdbc).update(contains("auth_version = COALESCE(auth_version, 0) + 1"), any(), any(), eq(7));

        EmergencyActionService xssMock = mock(EmergencyActionService.class);
        when(xssMock.companyName()).thenReturn("Jasvi");
        when(xssMock.appName()).thenReturn("Jasvi ERP");
        when(xssMock.getIncidentStatus("<script>alert(1)</script>")).thenReturn(
                new EmergencyActionService.IncidentStatus(false, "<script>alert(1)</script>", null, null, false, false, null, null, "Jasvi", "Jasvi ERP"));
        EmergencyActionController controller = new EmergencyActionController(xssMock);
        String html = controller.getIncidentStatus("<script>alert(1)</script>").getBody();
        assertNotNull(html);
        assertFalse(html.contains("<script>"), "Ticket ID must be HTML-escaped in emergency status response");
        assertTrue(html.contains("&lt;script&gt;"));
    }

    @Test
    void supportAllSettingsFiltersSecretsAndSuperAdminKeysForRegularUsers() {
        var staff = new AuthenticatedUser(9, "staff", "SALES");
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(staff, "", List.of()));

        JpaNativeRepository jdbc = new JpaNativeRepository() {
            @Override
            public <T> List<T> query(String sql, BiFunction<NativeRow, Integer, T> mapper, Object... args) {
                Map<String, String> rows = new LinkedHashMap<>();
                rows.put("company.name", "Jasvi Industries");
                rows.put("smtp.appPassword", "ENC:supersecret");
                rows.put("email.profile.sale.password", "ENC:deptsecret");
                rows.put("security.superadmin.mfa.enabled", "NO");
                rows.put("internal.private_token", "tok123");
                rows.forEach((k, v) -> {
                    NativeRow row = mock(NativeRow.class);
                    when(row.getString(1)).thenReturn(k);
                    when(row.getString(2)).thenReturn(v);
                    mapper.apply(row, 0);
                });
                return List.of();
            }
        };

        SupportService support = new SupportService(jdbc, mock(PaymentIntegrityService.class),
                mock(BusinessOperationsService.class), mock(AuditService.class));

        Map<String, String> exposed = support.allSettings("");
        assertEquals("Jasvi Industries", exposed.get("company.name"));
        assertFalse(exposed.containsKey("smtp.appPassword"));
        assertFalse(exposed.containsKey("email.profile.sale.password"));
        assertFalse(exposed.containsKey("security.superadmin.mfa.enabled"));
        assertFalse(exposed.containsKey("internal.private_token"));
    }
}

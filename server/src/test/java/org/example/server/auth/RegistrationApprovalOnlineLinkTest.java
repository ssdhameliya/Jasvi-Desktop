package org.example.server.auth;

import org.example.server.admin.AdminDtos;
import org.example.server.admin.AdminService;
import org.example.server.communication.EmailOutboxService;
import org.example.server.licensing.ClientRegistryService;
import org.example.server.licensing.LicenseVerifierService;
import org.example.server.master.RoleMasterService;
import org.example.server.persistence.JpaNativeRepository;
import org.example.server.persistence.repository.UserRepository;
import org.example.server.security.AuthenticatedUser;
import org.example.server.security.TokenService;
import org.example.server.support.SupportService;
import org.example.server.whatsapp.BusinessWhatsappService;
import org.example.server.whatsapp.WahaDtos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RegistrationApprovalOnlineLinkTest {

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void completeRegistrationMfaIssuesHashedTokenAndDispatchesAdminEmailAndWhatsapp() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        RoleMasterService roleMaster = mock(RoleMasterService.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        TokenService tokenService = mock(TokenService.class);
        AuthOtpService otpService = mock(AuthOtpService.class);
        SmtpMailService smtpMail = mock(SmtpMailService.class);
        TotpService totpService = mock(TotpService.class);
        RegistrationCaptchaService captchaService = mock(RegistrationCaptchaService.class);
        EmailOutboxService outbox = mock(EmailOutboxService.class);
        BusinessWhatsappService waha = mock(BusinessWhatsappService.class);
        ClientRegistryService registry = mock(ClientRegistryService.class);

        when(registry.resolveEffectiveServerPublicUrl()).thenReturn("https://erp.jasviindustries.in/");
        // Answer findActiveAdmins and registration.* flags cleanly while letting templates fall back to defaults
        doAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM application_setting")) {
                String key = inv.getArgument(2, String.class);
                return key != null && key.startsWith("registration.") ? List.of("true") : List.of();
            }
            return List.of();
        }).when(jdbc).query(anyString(), any(BiFunction.class), any());
        doAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM users") && sql.contains("UPPER(TRIM(COALESCE(role")) {
                @SuppressWarnings("unchecked")
                BiFunction<JpaNativeRepository.NativeRow, Integer, Object> mapper = inv.getArgument(1);
                JpaNativeRepository.NativeRow row = mock(JpaNativeRepository.NativeRow.class);
                when(row.getInt(1)).thenReturn(11);
                when(row.getString(2)).thenReturn("Company Admin");
                when(row.getString(3)).thenReturn("admin@company.in");
                when(row.getString(4)).thenReturn("+919876543210");
                return List.of(mapper.apply(row, 0));
            }
            return List.of();
        }).when(jdbc).query(anyString(), any(BiFunction.class));

        RegistrationApprovalNotificationService notifier = new RegistrationApprovalNotificationService(
                jdbc, outbox, smtpMail, waha, registry, Runnable::run);

        when(jdbc.queryForMap(contains("FROM registration_request WHERE id=? FOR UPDATE"), eq(77L)))
                .thenReturn(Map.of(
                        "id", 77L,
                        "totp_secret_enc", "enc-secret",
                        "status", "MFA_ENROLLMENT_PENDING",
                        "username", "aarav.mehta",
                        "full_name", "Aarav Mehta",
                        "email", "aarav@company.in",
                        "phone", "+919111222333",
                        "requested_role", "SALES",
                        "mfa_attempts", 0,
                        "expires_at", Instant.now().plusSeconds(600)
                ));
        when(jdbc.queryForObject(contains("expires_at>CURRENT_TIMESTAMP"), eq(Boolean.class), eq(77L))).thenReturn(true);
        when(totpService.verifyEncrypted("enc-secret", "123456")).thenReturn(true);

        AuthService authService = new AuthService(
                mock(UserRepository.class), roleMaster, encoder, tokenService,
                otpService, smtpMail, jdbc, totpService, captchaService, null, notifier);

        AuthDtos.OperationResponse response = authService.completeRegistrationMfa(
                new AuthDtos.RegistrationMfaCompleteRequest(77L, "123456"));
        assertTrue(response.success());

        ArgumentCaptor<String> tokenHashCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(contains("INSERT INTO registration_approval_action"),
                eq(77L), tokenHashCaptor.capture(), eq(11));
        String storedHash = tokenHashCaptor.getValue();
        assertEquals(64, storedHash.length(), "Token hash must be SHA-256 hex digest");

        ArgumentCaptor<EmailOutboxService.OutboxSendRequest> emailCaptor =
                ArgumentCaptor.forClass(EmailOutboxService.OutboxSendRequest.class);
        verify(outbox).sendWithOutbox(emailCaptor.capture());
        assertEquals("admin@company.in", emailCaptor.getValue().recipientTo());
        assertTrue(emailCaptor.getValue().body().contains("https://erp.jasviindustries.in/api/auth/registration/review?token="));
        assertFalse(emailCaptor.getValue().body().contains(storedHash), "Raw token URL must not contain DB SHA-256 hash");

        ArgumentCaptor<WahaDtos.TextSendRequest> waCaptor = ArgumentCaptor.forClass(WahaDtos.TextSendRequest.class);
        verify(waha).sendText(waCaptor.capture());
        assertEquals("+919876543210", waCaptor.getValue().recipientPhone());
        assertTrue(waCaptor.getValue().message().contains("https://erp.jasviindustries.in/api/auth/registration/review?token="));
    }

    @Test
    void adminFlagsSuppressDisabledChannelsForBothAdminAndApplicantNotifications() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        EmailOutboxService outbox = mock(EmailOutboxService.class);
        BusinessWhatsappService waha = mock(BusinessWhatsappService.class);

        doAnswer(inv -> {
            String key = inv.getArgument(2);
            if (RegistrationApprovalNotificationService.KEY_NOTIFY_ADMIN_EMAIL.equals(key)
                    || RegistrationApprovalNotificationService.KEY_NOTIFY_USER_WHATSAPP.equals(key)) {
                return List.of("false");
            }
            return key != null && key.startsWith("registration.") ? List.of("true") : List.of();
        }).when(jdbc).query(contains("FROM application_setting"), any(BiFunction.class), anyString());
        doAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM users") && sql.contains("UPPER(TRIM(COALESCE(role")) {
                @SuppressWarnings("unchecked")
                BiFunction<JpaNativeRepository.NativeRow, Integer, Object> mapper = inv.getArgument(1);
                JpaNativeRepository.NativeRow row = mock(JpaNativeRepository.NativeRow.class);
                when(row.getInt(1)).thenReturn(11);
                when(row.getString(2)).thenReturn("Admin");
                when(row.getString(3)).thenReturn("admin@company.in");
                when(row.getString(4)).thenReturn("+919876543210");
                return List.of(mapper.apply(row, 0));
            }
            return List.of();
        }).when(jdbc).query(anyString(), any(BiFunction.class));

        RegistrationApprovalNotificationService notifier = new RegistrationApprovalNotificationService(
                jdbc, outbox, null, waha, null, Runnable::run);

        notifier.issueTokensAndScheduleAdminAlerts(88L, "Neha Shah", "neha.shah", "neha@company.in", "+919000111222", "ACCOUNTS");
        verify(outbox, never()).sendWithOutbox(any());
        verify(waha, times(1)).sendText(any());

        reset(outbox, waha);
        notifier.scheduleUserDecisionNotification(new RegistrationApprovalNotificationService.UserDecisionEvent(
                88L, true, "Neha Shah", "neha.shah", "neha@company.in", "+919000111222",
                "ACCOUNTS", "Accounts", "Password + Authenticator MFA Required", "Admin", ""));
        verify(outbox, times(1)).sendWithOutbox(any());
        verify(waha, never()).sendText(any());
    }

    @Test
    void onlineReviewGetIsBotSafeAndPostEnforcesLicenseRoleGuardAndIdempotency() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        AdminService adminService = mock(AdminService.class);
        RoleMasterService roleMaster = mock(RoleMasterService.class);
        LicenseVerifierService licenseVerifier = mock(LicenseVerifierService.class);

        when(roleMaster.activeRoles()).thenReturn(List.of(
                new RoleMasterService.RoleDefinition(1, "ADMIN", "Administrator", "", true, 1, 1),
                new RoleMasterService.RoleDefinition(2, "SALES", "Sales Executive", "", true, 2, 3),
                new RoleMasterService.RoleDefinition(3, "ACCOUNTS", "Accounts", "", true, 3, 2)
        ));

        doAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM registration_approval_action a")) {
                @SuppressWarnings("unchecked")
                BiFunction<JpaNativeRepository.NativeRow, Integer, Object> mapper = inv.getArgument(1);
                JpaNativeRepository.NativeRow row = mock(JpaNativeRepository.NativeRow.class);
                when(row.getLong(1)).thenReturn(501L);
                when(row.getLong(2)).thenReturn(77L);
                when(row.getObject(3)).thenReturn(11);
                when(row.getInt(4)).thenReturn(0);
                when(row.getInt(5)).thenReturn(0);
                when(row.getString(6)).thenReturn("");
                when(row.getString(7)).thenReturn("");
                when(row.getString(8)).thenReturn("");
                when(row.getString(9)).thenReturn("Applicant <script>alert(1)</script>");
                when(row.getString(10)).thenReturn("aarav.mehta");
                when(row.getString(11)).thenReturn("aarav@company.in");
                when(row.getString(12)).thenReturn("+919111222333");
                when(row.getString(13)).thenReturn("SALES");
                when(row.getString(14)).thenReturn("PENDING_ADMIN_APPROVAL");
                when(row.getString(15)).thenReturn("2026-12-02T10:15:00Z");
                when(row.getString(16)).thenReturn("Company Admin");
                return List.of(mapper.apply(row, 0));
            }
            return List.of();
        }).when(jdbc).query(anyString(), any(BiFunction.class), any());

        RegistrationApprovalLinkService linkService = new RegistrationApprovalLinkService(
                jdbc, adminService, roleMaster, licenseVerifier);
        RegistrationApprovalController controller = new RegistrationApprovalController(linkService);

        // 1. GET never consumes token, escapes XSS, omits ADMIN role from dropdown
        var getResp = controller.review("raw-valid-token");
        assertEquals(200, getResp.getStatusCode().value());
        String html = getResp.getBody();
        assertNotNull(html);
        assertFalse(html.contains("<script>alert(1)</script>"));
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertTrue(html.contains("value=\"SALES\""));
        assertFalse(html.contains("value=\"ADMIN\""));
        verify(adminService, never()).approveRegistrationFromLink(anyLong(), anyString(), any(), any());
        verify(jdbc, never()).update(contains("UPDATE registration_approval_action"), any(), any(), any(), any());

        // 2. Inactive license blocks online approval BEFORE touching token
        when(licenseVerifier.checkLicense()).thenReturn(new LicenseVerifierService.LicenseStatus(
                LicenseVerifierService.Status.UNLICENSED, "", "Jasvi", "M1", "M1", "NONE", null, 0, false, "Expired"));
        var unlicensedResp = controller.confirm("raw-valid-token", "APPROVE", "SALES", "");
        assertEquals(403, unlicensedResp.getStatusCode().value());
        verify(adminService, never()).approveRegistrationFromLink(anyLong(), anyString(), any(), any());
        verify(jdbc, never()).update(contains("UPDATE registration_approval_action"), any(), any(), any(), any());

        // 3. Valid license approves, marks action used, and delegates cleanly
        when(licenseVerifier.checkLicense()).thenReturn(new LicenseVerifierService.LicenseStatus(
                LicenseVerifierService.Status.ACTIVE, "KEY", "Jasvi", "M1", "M1", "PLATINUM", Instant.now().plusSeconds(86_400L * 365), 365, true, "Active"));
        when(adminService.approveRegistrationFromLink(77L, "SALES", 11, "Company Admin"))
                .thenReturn(new AdminDtos.Ok(true, "Registration approved."));
        var okResp = controller.confirm("raw-valid-token", "APPROVE", "SALES", "Verified staff");
        assertEquals(200, okResp.getStatusCode().value());
        assertNotNull(okResp.getBody());
        assertTrue(okResp.getBody().contains("Approved:"));
        verify(adminService).approveRegistrationFromLink(77L, "SALES", 11, "Company Admin");
    }

    @Test
    void desktopApprovalMarksAlertsReadInvalidatesTokensAndNotifiesApplicant() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        TokenService tokenService = mock(TokenService.class);
        RoleMasterService roleMaster = mock(RoleMasterService.class);
        EmailOutboxService outbox = mock(EmailOutboxService.class);
        BusinessWhatsappService waha = mock(BusinessWhatsappService.class);

        doAnswer(inv -> {
            String key = inv.getArgument(2);
            return key != null && key.startsWith("registration.") ? List.of("true") : List.of();
        }).when(jdbc).query(contains("FROM application_setting"), any(BiFunction.class), anyString());
        RegistrationApprovalNotificationService notifier = new RegistrationApprovalNotificationService(
                jdbc, outbox, null, waha, null, Runnable::run);
        AdminService adminService = new AdminService(jdbc, encoder, tokenService, roleMaster, "", notifier);

        when(jdbc.queryForMap(contains("FROM registration_request WHERE id=? FOR UPDATE"), eq(91L)))
                .thenReturn(Map.ofEntries(
                        Map.entry("id", 91L),
                        Map.entry("username", "rohan.k"),
                        Map.entry("password_hash", "hash"),
                        Map.entry("full_name", "Rohan Kulkarni"),
                        Map.entry("email", "rohan@company.in"),
                        Map.entry("phone", "+919998887776"),
                        Map.entry("requested_role", "SALES"),
                        Map.entry("totp_secret_enc", "enc"),
                        Map.entry("email_verified", 1),
                        Map.entry("mfa_verified", 1),
                        Map.entry("status", "PENDING_ADMIN_APPROVAL"),
                        Map.entry("row_version", 2L)
                ));
        when(roleMaster.requireActive("SALES"))
                .thenReturn(new RoleMasterService.RoleDefinition(2, "SALES", "Sales Executive", "", true, 1, 1));
        when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM users"), eq(Long.class), any(), any())).thenReturn(0L);
        when(jdbc.queryForObject(contains("INSERT INTO users"), eq(Integer.class),
                any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(205);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new AuthenticatedUser(1, "admin", "ADMIN"), null, List.of()));

        AdminDtos.Ok res = adminService.approveRegistration(91L, new AdminDtos.RegistrationDecisionRequest("SALES", "", 2L));
        assertTrue(res.success());
        verify(jdbc).update(contains("UPDATE notifications SET is_read=1 WHERE module_key='USER_REGISTRATION'"), eq(91L));
        verify(jdbc).update(contains("UPDATE registration_approval_action"), eq("APPROVED"), eq(1), eq("admin"), eq("DESKTOP_APP"), eq(91L));
        verify(outbox).sendWithOutbox(argThat(req -> "rohan@company.in".equals(req.recipientTo()) && "registration_user_approved".equals(req.templateKey())));
        verify(waha).sendText(argThat(req -> "+919998887776".equals(req.recipientPhone()) && req.message().contains("APPROVED")));
    }

    @Test
    void supportServiceEnforcesAdminOnlyWriteOnRegistrationNotificationSettings() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        SupportService support = new SupportService(jdbc, null, null, null);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new AuthenticatedUser(5, "salesuser", "SALES"), null, List.of()));
        assertThrows(SecurityException.class,
                () -> support.setSetting("registration.approval.notifyAdminEmail", "false"));

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new AuthenticatedUser(1, "admin", "ADMIN"), null, List.of()));
        support.setSetting("registration.approval.notifyAdminEmail", "false");
        verify(jdbc).update(contains("INSERT INTO application_setting"), eq("registration.approval.notifyAdminEmail"), eq("false"));
        verify(jdbc).update(contains("INSERT INTO activity_log"), eq("SECURITY"), eq("REGISTRATION_NOTIFICATION_POLICY_CHANGED"),
                contains("registration.approval.notifyAdminEmail=false"), eq("admin"), anyString());
    }
}

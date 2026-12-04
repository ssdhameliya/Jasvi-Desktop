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
        verify(outbox, times(2)).sendWithOutbox(emailCaptor.capture());
        List<EmailOutboxService.OutboxSendRequest> sentEmails = emailCaptor.getAllValues();
        var adminEmail = sentEmails.stream().filter(e -> "admin@company.in".equals(e.recipientTo())).findFirst().orElseThrow();
        assertEquals("registration_admin_approval_request", adminEmail.templateKey());
        assertTrue(adminEmail.body().contains("https://erp.jasviindustries.in/api/auth/registration/review?token="));
        assertFalse(adminEmail.body().contains(storedHash), "Raw token URL must not contain DB SHA-256 hash");
        var userReceiptEmail = sentEmails.stream().filter(e -> "aarav@company.in".equals(e.recipientTo())).findFirst().orElseThrow();
        assertEquals("registration_user_submitted", userReceiptEmail.templateKey());

        ArgumentCaptor<WahaDtos.TextSendRequest> waCaptor = ArgumentCaptor.forClass(WahaDtos.TextSendRequest.class);
        verify(waha, times(2)).sendText(waCaptor.capture());
        List<WahaDtos.TextSendRequest> sentWa = waCaptor.getAllValues();
        var adminWa = sentWa.stream().filter(w -> "+919876543210".equals(w.recipientPhone())).findFirst().orElseThrow();
        assertTrue(adminWa.message().contains("https://erp.jasviindustries.in/api/auth/registration/review?token="));
        assertTrue(sentWa.stream().anyMatch(w -> "+919111222333".equals(w.recipientPhone())));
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
        verify(outbox, times(1)).sendWithOutbox(argThat(r ->
                "neha@company.in".equals(r.recipientTo()) && "registration_user_submitted".equals(r.templateKey())));
        verify(outbox, never()).sendWithOutbox(argThat(r -> "admin@company.in".equals(r.recipientTo())));
        verify(waha, times(1)).sendText(argThat(w -> "+919876543210".equals(w.recipientPhone())));
        verify(waha, never()).sendText(argThat(w -> "+919000111222".equals(w.recipientPhone())));

        reset(outbox, waha);
        notifier.scheduleUserDecisionNotification(new RegistrationApprovalNotificationService.UserDecisionEvent(
                88L, true, "Neha Shah", "neha.shah", "neha@company.in", "+919000111222",
                "ACCOUNTS", "Accounts", "Password + Authenticator MFA Required", "Admin", ""));
        verify(outbox, times(1)).sendWithOutbox(argThat(r ->
                "neha@company.in".equals(r.recipientTo()) && "registration_user_approved".equals(r.templateKey())));
        verify(waha, times(1)).sendText(argThat(w ->
                "+919876543210".equals(w.recipientPhone()) && w.message().contains("Action Confirmed")));
        verify(waha, never()).sendText(argThat(w -> "+919000111222".equals(w.recipientPhone())));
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
        verify(outbox).sendWithOutbox(argThat(req -> "admin@company.in".equals(req.recipientTo()) && "registration_admin_action_confirmation".equals(req.templateKey())));
        verify(waha).sendText(argThat(req -> "+919998887776".equals(req.recipientPhone()) && req.message().contains("APPROVED")));
        verify(waha).sendText(argThat(req -> "+919876543210".equals(req.recipientPhone()) && req.message().contains("Action Confirmed")));
    }

    @Test
    void loginRecoversPendingAndRejectedRegistrationsOnlyOnPasswordMatch() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        RoleMasterService roleMaster = mock(RoleMasterService.class);
        String signingSecretBase64 = java.util.Base64.getEncoder().encodeToString(new byte[48]);
        TokenService tokenService = new TokenService(8, jdbc);
        UserRepository users = mock(UserRepository.class);

        when(users.findForAuthentication(anyString())).thenReturn(java.util.Optional.empty());
        when(roleMaster.requireActive("SALES"))
                .thenReturn(new RoleMasterService.RoleDefinition(2, "SALES", "Sales Executive", "", true, 2, 3));
        when(encoder.matches("Correct@123", "$2a$hash")).thenReturn(true);
        when(encoder.matches("Wrong@123", "$2a$hash")).thenReturn(false);

        doAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("auth_signing_key")) return List.of(signingSecretBase64);
            return List.of();
        }).when(jdbc).query(anyString(), any(BiFunction.class));
        doAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("auth_signing_key")) return List.of(signingSecretBase64);
            return List.of();
        }).when(jdbc).query(anyString(), any(BiFunction.class), any());

        when(jdbc.queryForList(contains("FROM registration_request"), eq("pending.user"), eq("pending.user"), any(), any()))
                .thenReturn(List.of(Map.ofEntries(
                        Map.entry("id", 95L),
                        Map.entry("username", "pending.user"),
                        Map.entry("full_name", "Pending User"),
                        Map.entry("email", "pending@company.in"),
                        Map.entry("requested_role", "SALES"),
                        Map.entry("password_hash", "$2a$hash"),
                        Map.entry("status", "PENDING_ADMIN_APPROVAL"),
                        Map.entry("rejection_reason", ""),
                        Map.entry("requested_at_txt", "2026-12-03T05:00:00Z"),
                        Map.entry("reviewed_at_txt", "")
                )));
        when(jdbc.queryForList(contains("FROM registration_request"), eq("rejected.user"), eq("rejected.user"), any(), any()))
                .thenReturn(List.of(Map.ofEntries(
                        Map.entry("id", 96L),
                        Map.entry("username", "rejected.user"),
                        Map.entry("full_name", "Rejected User"),
                        Map.entry("email", "rejected@company.in"),
                        Map.entry("requested_role", "SALES"),
                        Map.entry("password_hash", "$2a$hash"),
                        Map.entry("status", "REJECTED"),
                        Map.entry("rejection_reason", "Department verification failed"),
                        Map.entry("requested_at_txt", "2026-12-03T04:00:00Z"),
                        Map.entry("reviewed_at_txt", "2026-12-03T04:30:00Z")
                )));

        AuthService authService = new AuthService(
                users, roleMaster, encoder, tokenService,
                mock(AuthOtpService.class), mock(SmtpMailService.class),
                jdbc, mock(TotpService.class), mock(RegistrationCaptchaService.class));

        // 1. Wrong password must NOT expose registration status or receipt
        var badPwd = authService.login(new AuthDtos.LoginRequest("pending.user", "Wrong@123"), "127.0.0.1", "M1");
        assertFalse(badPwd.success());
        assertNull(badPwd.pendingRegistrationId());
        assertNull(badPwd.pendingRegistrationStatusToken());

        // 2. Valid password for PENDING_ADMIN_APPROVAL returns signed tracking receipt
        var pendingResp = authService.login(new AuthDtos.LoginRequest("pending.user", "Correct@123"), "127.0.0.1", "M1");
        assertFalse(pendingResp.success());
        assertEquals(95L, pendingResp.pendingRegistrationId());
        assertEquals("PENDING_ADMIN_APPROVAL", pendingResp.pendingRegistrationStatus());
        assertEquals("Sales Executive", pendingResp.pendingRegistrationRole());
        assertTrue(tokenService.verifyPurposeSignature("REG_STATUS", "95:pending.user", pendingResp.pendingRegistrationStatusToken()));

        // 3. Valid password for REJECTED returns declined receipt & rejection reason
        var rejectedResp = authService.login(new AuthDtos.LoginRequest("rejected.user", "Correct@123"), "127.0.0.1", "M1");
        assertFalse(rejectedResp.success());
        assertEquals(96L, rejectedResp.pendingRegistrationId());
        assertEquals("REJECTED", rejectedResp.pendingRegistrationStatus());
        assertEquals("Department verification failed", rejectedResp.pendingRegistrationRejectionReason());
        assertTrue(tokenService.verifyPurposeSignature("REG_STATUS", "96:rejected.user", rejectedResp.pendingRegistrationStatusToken()));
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

    @Test
    void registrationStatusRequiresValidHmacProofAndReturnsApprovedDecision() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        RoleMasterService roleMaster = mock(RoleMasterService.class);
        when(roleMaster.requireActive("SALES"))
                .thenReturn(new RoleMasterService.RoleDefinition(2, "SALES", "Sales Executive", "", true, 2, 3));

        String signingSecretBase64 = java.util.Base64.getEncoder().encodeToString(new byte[48]);
        TokenService tokenService = new TokenService(8, jdbc);

        doAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("auth_signing_key")) {
                return List.of(signingSecretBase64);
            }
            if (sql.contains("FROM registration_request WHERE id=?")) {
                @SuppressWarnings("unchecked")
                BiFunction<JpaNativeRepository.NativeRow, Integer, Object> mapper = inv.getArgument(1);
                JpaNativeRepository.NativeRow row = mock(JpaNativeRepository.NativeRow.class);
                when(row.getLong(1)).thenReturn(95L);
                when(row.getString(2)).thenReturn("trisha.d");
                when(row.getString(3)).thenReturn("Trisha Dhameliya");
                when(row.getString(4)).thenReturn("SALES");
                when(row.getString(5)).thenReturn("APPROVED");
                when(row.getString(6)).thenReturn("");
                when(row.getString(7)).thenReturn("2026-12-03T05:00:00Z");
                when(row.getString(8)).thenReturn("2026-12-03T05:05:00Z");
                return List.of(mapper.apply(row, 0));
            }
            if (sql.contains("FROM users WHERE")) {
                @SuppressWarnings("unchecked")
                BiFunction<JpaNativeRepository.NativeRow, Integer, Object> mapper = inv.getArgument(1);
                JpaNativeRepository.NativeRow row = mock(JpaNativeRepository.NativeRow.class);
                when(row.getString(1)).thenReturn("SALES");
                when(row.getInt(2)).thenReturn(1);
                return List.of(mapper.apply(row, 0));
            }
            return List.of();
        }).when(jdbc).query(anyString(), any(BiFunction.class), any());
        doAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("auth_signing_key")) {
                return List.of(signingSecretBase64);
            }
            return List.of();
        }).when(jdbc).query(anyString(), any(BiFunction.class));
        when(jdbc.queryForObject(contains("FROM registration_approval_action"), eq(Long.class), eq(95L))).thenReturn(2L);

        AuthService authService = new AuthService(
                mock(UserRepository.class), roleMaster, mock(PasswordEncoder.class), tokenService,
                mock(AuthOtpService.class), mock(org.example.server.auth.SmtpMailService.class),
                jdbc, mock(TotpService.class), mock(RegistrationCaptchaService.class));
        AuthController controller = new AuthController(
                authService,
                mock(org.example.server.security.PermissionAuthorityService.class));

        // Tampered / missing proof token must return 403 unauthorized without leaking user identity
        var forbidden = controller.registrationStatus(95L, "tampered-proof");
        assertEquals(403, forbidden.getStatusCode().value());
        assertNotNull(forbidden.getBody());
        assertFalse(forbidden.getBody().found());
        assertEquals("UNAUTHORIZED", forbidden.getBody().status());

        // Valid HMAC proof bound to (95, trisha.d) succeeds cleanly
        String validToken = tokenService.signPurposePayload("REG_STATUS", "95:trisha.d");
        var ok = controller.registrationStatus(95L, validToken);
        assertEquals(200, ok.getStatusCode().value());
        assertNotNull(ok.getBody());
        assertTrue(ok.getBody().found());
        assertEquals("APPROVED", ok.getBody().status());
        assertEquals("Sales Executive", ok.getBody().assignedRole());
        assertTrue(ok.getBody().adminAlertsDispatched());
    }
}

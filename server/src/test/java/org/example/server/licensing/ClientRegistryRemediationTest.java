package org.example.server.licensing;

import org.example.server.auth.SmtpMailService;
import org.example.server.communication.EmailOutboxService;
import org.example.server.persistence.JpaNativeRepository;
import org.example.server.security.AuthenticatedUser;
import org.example.server.whatsapp.BusinessWhatsappService;
import org.example.server.whatsapp.WahaDtos;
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

    @Test
    void samePlanActiveRequestIsBlockedWhileUpgradeAndNearExpiryAreAllowedAndSuperAdminEmailed() throws Exception {
        java.sql.Timestamp active200d = java.sql.Timestamp.from(Instant.now().plus(200, java.time.temporal.ChronoUnit.DAYS));
        java.sql.Timestamp nearExpiry15d = java.sql.Timestamp.from(Instant.now().plus(15, java.time.temporal.ChronoUnit.DAYS));

        JpaNativeRepository goldActiveJdbc = new JpaNativeRepository() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("FROM licensed_client_registry")) {
                    return List.of(Map.of("company_name", "Apex Flows", "tier", "GOLD", "status", "ACTIVE", "valid_until", active200d));
                }
                return List.of();
            }
        };
        SmtpMailService mail = mock(SmtpMailService.class);
        when(mail.isConfigured()).thenReturn(true);
        ClientRegistryService goldService = new ClientRegistryService(goldActiveJdbc, null, mail);
        LicensingApiController api = new LicensingApiController(mock(LicenseVerifierService.class), goldService);

        var conflict = api.selfRegister(Map.of(
                "companyName", "Apex Flows",
                "machineId", "AAAA-BBBB-CCCC-0001",
                "requestedTier", "GOLD",
                "utrReference", "UTR123456"
        ), new MockHttpServletRequest());
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());

        var downgradeConflict = api.selfRegister(Map.of(
                "companyName", "Apex Flows",
                "machineId", "AAAA-BBBB-CCCC-0001",
                "requestedTier", "SILVER",
                "utrReference", "UTR123456"
        ), new MockHttpServletRequest());
        assertEquals(HttpStatus.CONFLICT, downgradeConflict.getStatusCode());

        java.util.concurrent.CountDownLatch mailLatch = new java.util.concurrent.CountDownLatch(1);
        SmtpMailService upgradeMail = mock(SmtpMailService.class);
        when(upgradeMail.isConfigured()).thenReturn(true);
        doAnswer(inv -> {
            mailLatch.countDown();
            return null;
        }).when(upgradeMail).sendBusiness(eq("super@jasvi.in"), contains("PLATINUM"), anyString());

        JpaNativeRepository upgradeJdbc = new JpaNativeRepository() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("WHERE UPPER(REPLACE(machine_id")) {
                    return List.of(Map.of("company_name", "Apex Flows", "tier", "GOLD", "status", "ACTIVE", "valid_until", active200d));
                }
                if (sql.contains("WHERE UPPER(TRIM(company_name)) = 'JASVI INDUSTRIES'")) {
                    return List.of(Map.of("email", "super@jasvi.in", "phone", "9876543210"));
                }
                if (sql.contains("FROM licensing_registration_lead WHERE machine_id = ? ORDER BY id DESC")) {
                    return List.of(Map.of("id", 42L, "status", "PENDING", "company_name", "Apex Flows", "requested_tier", "PLATINUM"));
                }
                return List.of();
            }

            @Override
            public int update(String sql, Object... args) {
                return 1;
            }
        };
        ClientRegistryService upgradeService = new ClientRegistryService(upgradeJdbc, null, upgradeMail);
        upgradeService.registerLead(Map.of(
                "companyName", "Apex Flows",
                "machineId", "AAAABBBBCCCC0001",
                "requestedTier", "PLATINUM",
                "utrReference", "UTR998877"
        ));
        assertTrue(mailLatch.await(3, java.util.concurrent.TimeUnit.SECONDS),
                "Super Admin must receive an email when an upgrade/purchase request is submitted");

        JpaNativeRepository renewalJdbc = new JpaNativeRepository() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("WHERE UPPER(REPLACE(machine_id")) {
                    return List.of(Map.of("company_name", "Apex Flows", "tier", "GOLD", "status", "ACTIVE", "valid_until", nearExpiry15d));
                }
                if (sql.contains("FROM licensing_registration_lead WHERE machine_id = ? ORDER BY id DESC")) {
                    return List.of(Map.of("id", 43L, "status", "PENDING", "company_name", "Apex Flows", "requested_tier", "GOLD"));
                }
                return List.of();
            }

            @Override
            public int update(String sql, Object... args) {
                return 1;
            }
        };
        ClientRegistryService renewalService = new ClientRegistryService(renewalJdbc, null, null);
        Map<String, Object> renewedLead = renewalService.registerLead(Map.of(
                "companyName", "Apex Flows",
                "machineId", "AAAABBBBCCCC0001",
                "requestedTier", "GOLD",
                "utrReference", "UTR555666"
        ));
        assertEquals(43L, renewedLead.get("id"));
    }

    @Test
    void unlicensedLocalInstallReturnsUnlicensedAndBlocksNonHqBootstrapUntilActivated() {
        List<String> sqlLog = new ArrayList<>();
        org.springframework.transaction.PlatformTransactionManager txMgr = mock(org.springframework.transaction.PlatformTransactionManager.class);
        when(txMgr.getTransaction(any())).thenReturn(new org.springframework.transaction.support.SimpleTransactionStatus());

        JpaNativeRepository emptyLicenseJdbc = new JpaNativeRepository() {
            @Override
            public <T> List<T> query(String sql, java.util.function.BiFunction<NativeRow, Integer, T> mapper, Object... args) {
                return List.of();
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                return List.of();
            }

            @Override
            public int update(String sql, Object... args) {
                sqlLog.add(sql);
                return 1;
            }
        };
        LicenseVerifierService verifier = new LicenseVerifierService(emptyLicenseJdbc, txMgr, false);
        LicenseVerifierService.LicenseStatus status = verifier.checkLicense();
        assertEquals(LicenseVerifierService.Status.UNLICENSED, status.status());
        assertFalse(status.isWriteAllowed());

        org.example.server.setup.SetupService setup = new org.example.server.setup.SetupService(
                emptyLicenseJdbc,
                mock(org.springframework.security.crypto.password.PasswordEncoder.class),
                mock(org.example.server.master.RoleMasterService.class),
                verifier,
                null
        );
        var wsResp = setup.initializeWorkspace(new org.example.server.setup.SetupDtos.WorkspaceInitRequest(
                "External Buyer Pvt Ltd", "9999988888", "buyer@example.com", "", "Mumbai"
        ));
        assertTrue(wsResp.success());
        assertTrue(sqlLog.stream().anyMatch(s -> s.contains("DELETE FROM app_license WHERE license_key = 'JASVI-GOLD-628898'")),
                "Non-HQ workspace init must purge pre-seeded JASVI-GOLD placeholder row");

        assertThrows(IllegalStateException.class, () -> setup.bootstrap(new org.example.server.setup.SetupDtos.BootstrapRequest(
                "External Buyer Pvt Ltd", "9999988888", "buyer@example.com", "", "Mumbai",
                "Buyer Admin", "admin", "admin@example.com", "AdminPass123"
        )), "Creating initial Admin before license activation must be rejected on non-HQ workstations");
    }

    @Test
    void checkLeadStatusIncludesLatestPendingLeadMetadataAlongsideActiveUpgradeableClient() {
        JpaNativeRepository jdbc = new JpaNativeRepository() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("FROM licensed_client_registry")) {
                    return List.of(Map.of(
                            "id", 10L,
                            "company_name", "Apex Flows",
                            "machine_id", "AAAABBBBCCCC0001",
                            "tier", "GOLD",
                            "valid_until", "2027-06-01T00:00:00Z",
                            "status", "ACTIVE",
                            "license_payload_enc", "{signed}",
                            "license_key", "JASVI-GOLD-10"
                    ));
                }
                if (sql.contains("FROM licensing_registration_lead")) {
                    return List.of(Map.of(
                            "id", 44L,
                            "company_name", "Apex Flows",
                            "status", "PENDING",
                            "requested_tier", "PLATINUM",
                            "utr_reference", "UTR998877",
                            "created_at", "2026-12-03T05:00:00Z",
                            "updated_at", "2026-12-03T05:01:00Z"
                    ));
                }
                return List.of();
            }
        };
        ClientRegistryService service = new ClientRegistryService(jdbc, null, null);
        Map<String, Object> status = service.checkLeadStatus("AAAA-BBBB-CCCC-0001");
        assertEquals("ACTIVE", status.get("status"));
        assertEquals("GOLD", status.get("tier"));
        assertEquals("PENDING", status.get("leadStatus"));
        assertEquals(44L, status.get("leadId"));
        assertEquals("PLATINUM", status.get("requestedTier"));
        assertEquals("UTR998877", status.get("utrReference"));
    }

    @Test
    void leadSubmissionAndRejectionAlertBothClientAndSuperAdminWithConfirmations() throws Exception {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        EmailOutboxService outbox = mock(EmailOutboxService.class);
        SmtpMailService mail = mock(SmtpMailService.class);
        BusinessWhatsappService waha = mock(BusinessWhatsappService.class);
        when(waha.sendText(any())).thenReturn(new WahaDtos.SendResponse(true, "sent", null, null, null));

        // SuperAdmin resolved from licensing_client_registry master row + settings
        doAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM licensed_client_registry") && sql.contains("JASVI INDUSTRIES")) {
                return List.of(Map.of("email", "super@jasviindustries.in", "phone", "+919900112233"));
            }
            if (sql.contains("FROM users") && sql.contains("'ADMIN'")) {
                return List.of(Map.of("full_name", "Ramesh Buyer", "email", "buyer@clientco.in", "phone", "+919888776655"));
            }
            if (sql.contains("FROM licensed_client_registry WHERE")) {
                return List.of();
            }
            if (sql.contains("FROM licensing_registration_lead WHERE id = ?")) {
                return List.of(Map.ofEntries(
                        Map.entry("id", 55L),
                        Map.entry("company_name", "ClientCo Pvt Ltd"),
                        Map.entry("machine_id", "DDDDEEEEFFFF0001"),
                        Map.entry("contact_person", "Ramesh Buyer"),
                        Map.entry("phone", "+919888776655"),
                        Map.entry("email", "buyer@clientco.in"),
                        Map.entry("requested_tier", "PLATINUM"),
                        Map.entry("utr_reference", "UTR778899001122"),
                        Map.entry("payment_amount", 8850.00),
                        Map.entry("requested_days", 365),
                        Map.entry("status", "PENDING")
                ));
            }
            if (sql.contains("FROM licensing_registration_lead WHERE machine_id = ? AND UPPER(status) = 'PENDING'")) {
                return List.of();
            }
            if (sql.contains("FROM licensing_registration_lead WHERE machine_id = ?")) {
                return List.of(Map.ofEntries(
                        Map.entry("id", 55L),
                        Map.entry("company_name", "ClientCo Pvt Ltd"),
                        Map.entry("machine_id", "DDDDEEEEFFFF0001"),
                        Map.entry("contact_person", "Ramesh Buyer"),
                        Map.entry("phone", "+919888776655"),
                        Map.entry("email", "buyer@clientco.in"),
                        Map.entry("requested_tier", "PLATINUM"),
                        Map.entry("utr_reference", "UTR778899001122"),
                        Map.entry("payment_amount", 8850.00),
                        Map.entry("requested_days", 365),
                        Map.entry("status", "PENDING")
                ));
            }
            if (sql.contains("FROM licensing_registration_lead")) {
                return List.of(Map.ofEntries(
                        Map.entry("id", 55L),
                        Map.entry("company_name", "ClientCo Pvt Ltd"),
                        Map.entry("status", "REJECTED"),
                        Map.entry("requested_tier", "PLATINUM"),
                        Map.entry("utr_reference", "UTR778899001122"),
                        Map.entry("rejection_reason", "UTR not settled in bank"),
                        Map.entry("created_at", "2026-12-03T06:00:00Z"),
                        Map.entry("updated_at", "2026-12-03T06:10:00Z"),
                        Map.entry("reviewed_at", "2026-12-03T06:10:00Z")
                ));
            }
            return List.of();
        }).when(jdbc).queryForList(anyString(), any());
        when(jdbc.queryForList(anyString())).thenReturn(List.of());
        when(jdbc.query(anyString(), any(java.util.function.BiFunction.class), any())).thenReturn(List.of());
        when(jdbc.queryForObject(anyString(), eq(String.class))).thenReturn(null);

        ClientRegistryService service = new ClientRegistryService(jdbc, waha, mail);
        var field = ClientRegistryService.class.getDeclaredField("emailOutboxService");
        field.setAccessible(true);
        field.set(service, outbox);

        // 1. Submitting UTR with omitted email/phone enriches ClientCo contact and alerts BOTH SuperAdmin & ClientCo
        Map<String, Object> submitted = service.registerLead(Map.of(
                "companyName", "ClientCo Pvt Ltd",
                "machineId", "DDDD-EEEE-FFFF-0001",
                "requestedTier", "PLATINUM",
                "utrReference", "UTR778899001122",
                "paymentAmount", 8850.00
        ));
        assertEquals(55L, submitted.get("id"));
        verify(outbox, timeout(2000)).sendWithOutbox(argThat(r ->
                "super@jasviindustries.in".equals(r.recipientTo()) && "superadmin_purchase_request".equals(r.templateKey())));
        verify(outbox, timeout(2000)).sendWithOutbox(argThat(r ->
                "buyer@clientco.in".equals(r.recipientTo()) && "license_client_request_submitted".equals(r.templateKey())));
        verify(waha, timeout(2000)).sendText(argThat(w -> "+919900112233".equals(w.recipientPhone())));
        verify(waha, timeout(2000)).sendText(argThat(w -> "+919888776655".equals(w.recipientPhone())));

        // 2. Super Admin rejection persists remarks and notifies BOTH ClientCo AND SuperAdmin confirmation
        reset(outbox, waha);
        when(waha.sendText(any())).thenReturn(new WahaDtos.SendResponse(true, "sent", null, null, null));
        Map<String, Object> rejected = service.rejectLead(55L, "UTR not settled in bank", "superadmin");
        assertEquals("REJECTED", rejected.get("status"));
        assertEquals("UTR not settled in bank", rejected.get("rejectionReason"));
        verify(jdbc).update(contains("SET status = 'REJECTED', rejection_reason = ?"), eq("UTR not settled in bank"), eq(55L));
        verify(outbox, timeout(2000)).sendWithOutbox(argThat(r ->
                "buyer@clientco.in".equals(r.recipientTo()) && "license_client_rejected".equals(r.templateKey())));
        verify(outbox, timeout(2000)).sendWithOutbox(argThat(r ->
                "super@jasviindustries.in".equals(r.recipientTo()) && "superadmin_lead_action_confirmation".equals(r.templateKey())));
        verify(waha, timeout(2000)).sendText(argThat(w -> "+919888776655".equals(w.recipientPhone()) && w.message().contains("UTR not settled in bank")));
        verify(waha, timeout(2000)).sendText(argThat(w -> "+919900112233".equals(w.recipientPhone()) && w.message().contains("REJECTED")));

        // 3. checkLeadStatus exposes rejectionReason for returning workstations
        Map<String, Object> leadCheck = service.checkLeadStatus("DDDD-EEEE-FFFF-0001");
        assertEquals("REJECTED", leadCheck.get("leadStatus"));
        assertEquals("UTR not settled in bank", leadCheck.get("rejectionReason"));
    }
}

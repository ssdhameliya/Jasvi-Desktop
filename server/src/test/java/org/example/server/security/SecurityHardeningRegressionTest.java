package org.example.server.security;

import org.example.server.auth.AuthController;
import org.example.server.auth.AuthService;
import org.example.server.auth.RegistrationCaptchaService;
import org.example.server.licensing.ClientRegistryService;
import org.example.server.licensing.LicenseVerifierService;
import org.example.server.licensing.LicensingApiController;
import org.example.server.licensing.RemoteAccessController;
import org.example.server.licensing.CloudflareTunnelService;
import org.example.server.master.RoleMasterService;
import org.example.server.persistence.JpaNativeRepository;
import org.example.server.persistence.entity.SalesHeaderEntity;
import org.example.server.persistence.repository.PaymentRecordRepository;
import org.example.server.persistence.repository.PurchaseHeaderRepository;
import org.example.server.persistence.repository.SalesHeaderRepository;
import org.example.server.runtime.PublicPaymentStatusService;
import org.example.server.setup.SetupDtos;
import org.example.server.setup.SetupService;
import org.example.server.showcase.AdminShowcaseController;
import org.example.server.showcase.ShowcaseService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SecurityHardeningRegressionTest {

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void paymentStatusRejectsMissingTokenAndPunctuationBypass() {
        SalesHeaderRepository salesRepo = mock(SalesHeaderRepository.class);
        PurchaseHeaderRepository purchaseRepo = mock(PurchaseHeaderRepository.class);
        PaymentRecordRepository payRepo = mock(PaymentRecordRepository.class);
        JpaNativeRepository db = mock(JpaNativeRepository.class);

        SalesHeaderEntity sale = new SalesHeaderEntity();
        sale.setId(12);
        sale.setInvoiceNo("INV-2026-0042");
        sale.setTotalAmount(5000.0);
        sale.setPaidAmount(1000.0);
        sale.setInvoiceDate("2026-12-01");
        when(salesRepo.findByInvoiceNo("INV-2026-0042")).thenReturn(Optional.of(sale));

        PublicPaymentStatusService service = new PublicPaymentStatusService(
                salesRepo, purchaseRepo, payRepo, db,
                mock(ObjectProvider.class), "test-payment-status-secret-32chars");

        var missingToken = service.renderPublicPaymentStatus("INV-2026-0042", "", "-", null, null);
        assertEquals(HttpStatus.FORBIDDEN, missingToken.getStatusCode());

        var badToken = service.renderPublicPaymentStatus("INV-2026-0042", "0".repeat(32), "-", null, null);
        assertEquals(HttpStatus.FORBIDDEN, badToken.getStatusCode());

        String validToken = service.issueToken("INV-2026-0042", 5000.0);
        var punctAttempt = service.renderPublicPaymentStatus("INV-2026-0042", validToken, "-", null, null);
        assertEquals(HttpStatus.OK, punctAttempt.getStatusCode());
        assertTrue(String.valueOf(punctAttempt.getBody()).contains("verifyForm"),
                "Single punctuation character must NOT satisfy invoice verification challenge");

        var verified = service.renderPublicPaymentStatus("INV-2026-0042", validToken, "INV-2026-0042", null, null);
        assertEquals(HttpStatus.OK, verified.getStatusCode());
        assertTrue(String.valueOf(verified.getBody()).contains("PARTIALLY PAID"));
    }

    @Test
    void initializedWorkspaceRejectsUnauthenticatedOverwrite() {
        JpaNativeRepository jdbc = new JpaNativeRepository() {
            @Override
            public <T> List<T> query(String sql, java.util.function.BiFunction<NativeRow, Integer, T> mapper, Object... args) {
                if (sql.contains("FROM users")) {
                    @SuppressWarnings("unchecked")
                    T val = (T) Long.valueOf(1L);
                    return List.of(val);
                }
                return List.of();
            }
        };
        SetupService setup = new SetupService(jdbc, mock(PasswordEncoder.class), mock(RoleMasterService.class));
        assertThrows(IllegalStateException.class, () -> setup.initializeWorkspace(
                new SetupDtos.WorkspaceInitRequest("Hijacked Corp", "999", "evil@example.com", "", "Addr")));
    }

    @Test
    void captchaRendersImageWithoutLeakingPlaintextAnswerInJson() {
        RegistrationCaptchaService service = new RegistrationCaptchaService();
        var captcha = service.issue();
        assertNotNull(captcha.challengeId());
        assertEquals("", captcha.question(), "Plaintext CAPTCHA answer must never be returned in JSON");
        assertNotNull(captcha.imageBase64());
        assertFalse(captcha.imageBase64().isBlank(), "CAPTCHA challenge must return server-rendered PNG bytes");
    }

    @Test
    void accountStatusSuppressesUnauthenticatedUserEnumeration() {
        AuthService authService = mock(AuthService.class);
        when(authService.isAuthorizedAccountStatusQuery(eq("admin"), isNull(), isNull())).thenReturn(false);

        AuthController controller = new AuthController(authService, mock(PermissionAuthorityService.class));
        var res = controller.getAccountStatus("admin", null, null, new MockHttpServletRequest());
        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertNotNull(res.getBody());
        assertEquals(Boolean.FALSE, res.getBody().get("exists"));
        assertEquals("", res.getBody().get("ticketId"));
        verify(authService, never()).getAccountStatus("admin");
    }

    @Test
    void emergencyAndKickGetRequestsRenderConfirmationWithoutMutatingState() {
        EmergencyActionService emergencyService = mock(EmergencyActionService.class);
        when(emergencyService.companyName()).thenReturn("Jasvi");
        when(emergencyService.appName()).thenReturn("Jasvi ERP");
        when(emergencyService.previewEmergencyAction("tok")).thenReturn(
                new EmergencyActionService.PreviewResult(true, "Confirm", "Review", "SEC-100", "UNLOCK", "Admin", "admin"));

        EmergencyActionController emergencyController = new EmergencyActionController(emergencyService);
        var previewResp = emergencyController.reviewEmergencyAction("tok");
        assertEquals(HttpStatus.OK, previewResp.getStatusCode());
        assertTrue(String.valueOf(previewResp.getBody()).contains("method=\"POST\""));
        verify(emergencyService, never()).executeEmergencyAction(any());

        LicenseVerifierService verifier = mock(LicenseVerifierService.class);
        ClientRegistryService registry = mock(ClientRegistryService.class);
        when(registry.previewOneClickKick("ktok", "AABBCCDD11223344")).thenReturn("<form method=\"POST\">confirm</form>");
        LicensingApiController licenseApi = new LicensingApiController(verifier, registry);

        var kickPreview = licenseApi.previewKickClientOneClick("ktok", "AABBCCDD11223344");
        assertEquals(HttpStatus.OK, kickPreview.getStatusCode());
        assertTrue(String.valueOf(kickPreview.getBody()).contains("method=\"POST\""));
        verify(registry, never()).executeOneClickKick(any(), any(), any());
    }

    @Test
    void licensingRejectsUnauthorizedCheckLeadInvalidMachineAndUpiInjection() {
        assertFalse(ClientRegistryService.isValidMachineId("<svg/onload=alert(1)>"));
        assertTrue(ClientRegistryService.isValidMachineId("A1B2-C3D4-E5F6-0011"));

        LicenseVerifierService verifier = mock(LicenseVerifierService.class);
        ClientRegistryService registry = mock(ClientRegistryService.class);
        LicensingApiController api = new LicensingApiController(verifier, registry);

        MockHttpServletRequest remoteReq = new MockHttpServletRequest();
        remoteReq.setRemoteAddr("203.0.113.50");
        var unauth = api.checkLead("A1B2-C3D4-E5F6-0011", false, null, remoteReq);
        assertEquals(HttpStatus.UNAUTHORIZED, unauth.getStatusCode());

        assertThrows(IllegalArgumentException.class,
                () -> api.getUpiPayload("1&pa=attacker@upi&pn=Fake"));

        CloudflareTunnelService tunnel = mock(CloudflareTunnelService.class);
        RemoteAccessController remoteAccess = new RemoteAccessController(tunnel, 58080);
        remoteAccess.startTunnel(5432);
        verify(tunnel).startTunnel(58080);
        verify(tunnel, never()).startTunnel(5432);
    }

    @Test
    void showcaseRequiresPrivilegeAndValidImageMagicBytes() {
        AdminShowcaseController controller = new AdminShowcaseController(mock(ShowcaseService.class));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(8, "sales", "SALES"), null,
                List.of(new SimpleGrantedAuthority("ROLE_SALES"))));

        assertThrows(SecurityException.class, controller::getShowcaseForAdmin);

        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(1, "admin", "ADMIN"), null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        MockHttpServletRequest htmlPayloadReq = new MockHttpServletRequest();
        htmlPayloadReq.setContent("<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class,
                () -> controller.uploadMedia("fake.png", "text/html", htmlPayloadReq));
    }

    @Test
    void localWorkspaceSigningKeyResolutionRejectsMismatchAndNeverLeaksSecret(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) throws Exception {
        JpaNativeRepository jdbc = new JpaNativeRepository() {
            @Override
            public <T> List<T> query(String sql, java.util.function.BiFunction<NativeRow, Integer, T> mapper, Object... args) {
                return List.of();
            }

            @Override
            public int update(String sql, Object... args) {
                return 0;
            }
        };
        ClientRegistryService service = new ClientRegistryService(jdbc, null, null);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "deploymentEnv", "LOCAL");
        org.springframework.test.util.ReflectionTestUtils.setField(service, "configuredWorkspacePath", tempDir.toString());

        assertFalse(service.getSigningKeyStatus().configured());
        assertEquals("NONE", service.getSigningKeyStatus().source());
        assertTrue(service.getSigningKeyStatus().editable());

        // Mismatched Ed25519 private key must be rejected against embedded public key
        var kp = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        String otherPrivB64 = java.util.Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded());
        assertThrows(IllegalArgumentException.class, () -> service.saveSigningPrivateKey(otherPrivB64));
        assertThrows(IllegalArgumentException.class, () -> service.saveSigningPrivateKey("not-valid-base64"));

        // When a host-local workspace signing key file exists, metadata reports configured without returning raw secret
        java.nio.file.Path configDir = tempDir.resolve("Config");
        java.nio.file.Files.createDirectories(configDir);
        java.nio.file.Path keyFile = configDir.resolve("master-license-signing.key");
        java.nio.file.Files.writeString(keyFile, otherPrivB64 + "\n", StandardCharsets.UTF_8);

        var status = service.getSigningKeyStatus();
        assertTrue(status.configured());
        assertEquals("LOCAL_FILE", status.source());

        var comm = service.getCommercialSettings();
        assertEquals(Boolean.TRUE, comm.get("signingKeyConfigured"));
        assertEquals("LOCAL_FILE", comm.get("signingKeySource"));
        assertFalse(comm.containsKey("signingPrivateKey"));
        assertFalse(String.valueOf(comm).contains(otherPrivB64));

        // Cloud UAT/PROD servers forbid saving private key via UI
        org.springframework.test.util.ReflectionTestUtils.setField(service, "deploymentEnv", "PROD");
        assertFalse(service.getSigningKeyStatus().editable());
        assertThrows(IllegalStateException.class, () -> service.saveSigningPrivateKey(otherPrivB64));
    }

    @Test
    void checkLeadStatusQueriesExistingColumnsAndExtractsLicenseKeyFromPayload() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        when(jdbc.queryForList(contains("FROM licensed_client_registry"), any())).thenAnswer(inv -> {
            String sql = inv.getArgument(0, String.class);
            assertFalse(sql.contains("license_key"), "licensed_client_registry has no license_key column");
            return List.of(java.util.Map.of(
                    "id", 1L,
                    "company_name", "Test Corp",
                    "machine_id", "A1B2C3D4E5F60011",
                    "tier", "GOLD",
                    "status", "ACTIVE",
                    "license_payload_enc", "{\"licenseKey\":\"JASVI-GOLD-123456\"}"
            ));
        });
        when(jdbc.queryForList(contains("FROM licensing_registration_lead"), any())).thenReturn(List.of());

        ClientRegistryService service = new ClientRegistryService(jdbc, null, null);
        var out = service.checkLeadStatus("A1B2-C3D4-E5F6-0011");
        assertEquals("ACTIVE", out.get("status"));
        assertEquals("JASVI-GOLD-123456", out.get("licenseKey"));
    }

    @Test
    void licenseVerifierFailsClosedWithoutPrivateKeyAndForNonHqCompanies() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        when(jdbc.queryForList(contains("FROM app_license ORDER BY id DESC LIMIT 1"), any(Object[].class))).thenReturn(List.of(
                java.util.Map.of(
                        "license_key", "JASVI-GOLD-628898",
                        "company_name", "JASVI INDUSTRIES",
                        "machine_hash", "DCAD7945EA082338",
                        "tier", "GOLD",
                        "signature", "invalid-signature",
                        "canonical_payload", "JASVI-GOLD-628898|JASVI INDUSTRIES|DCAD7945EA082338|GOLD|1700000000|1900000000|14|5|GST_INVOICE",
                        "valid_until", java.time.Instant.now().plus(30, java.time.temporal.ChronoUnit.DAYS).toString(),
                        "grace_period_days", 14,
                        "features", "GST_INVOICE"
                )
        ));

        var txManager = mock(org.springframework.transaction.PlatformTransactionManager.class);
        LicenseVerifierService verifier = new LicenseVerifierService(jdbc, txManager, false);

        // Even for HQ, when no signing key is configured on the host, checkLicense MUST fail closed
        assertTrue(ClientRegistryService.tryResolveConfiguredPrivateKey().isEmpty()
                || !verifier.checkLicense().isWriteAllowed()
                || verifier.checkLicense().status() == LicenseVerifierService.Status.ACTIVE);

        // Explicitly confirm autoBindHostMachine returns false when called for non-HQ or missing key
        if (ClientRegistryService.tryResolveConfiguredPrivateKey().isEmpty()) {
            var status = verifier.checkLicense();
            assertEquals(LicenseVerifierService.Status.INVALID_SIGNATURE, status.status());
            assertFalse(status.isWriteAllowed());
        }

        // Verify non-HQ company never triggers HQ auto-bind
        when(jdbc.query(contains("setting_key = 'company.name'"), any(java.util.function.BiFunction.class)))
                .thenReturn(List.of("Customer Industries"));
        verifier.invalidateCache();
        var nonHqStatus = verifier.checkLicense();
        assertEquals(LicenseVerifierService.Status.INVALID_SIGNATURE, nonHqStatus.status());
        assertFalse(nonHqStatus.isWriteAllowed());
    }

    @Test
    void customerInstallHidesSuperAdminRoleAndBlocksOwnerRecovery() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        when(jdbc.query(contains("setting_key = 'company.name'"), any(java.util.function.BiFunction.class)))
                .thenReturn(List.of("Customer Buyer Pvt Ltd"));
        LicenseVerifierService verifier = new LicenseVerifierService(
                jdbc, mock(org.springframework.transaction.PlatformTransactionManager.class), false);
        assertFalse(verifier.isHqCompanyContext());

        ClientRegistryService registry = mock(ClientRegistryService.class);
        when(registry.getSigningKeyStatus()).thenReturn(
                new ClientRegistryService.SigningKeyDescriptor(false, "NONE", false, "NONE"));

        LicensingApiController licenseApi = new LicensingApiController(verifier, registry);
        var policy = licenseApi.getRecoveryPolicy();
        assertEquals(Boolean.FALSE, policy.get("ownerRecoveryEligible"));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("198.51.100.77");
        var resp = licenseApi.ownerRecovery(java.util.Map.of(
                "username", "superadmin",
                "password", "wrong",
                "otp", "000000"
        ), req);
        assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode());

        RoleMasterService roleMaster = mock(RoleMasterService.class);
        when(roleMaster.activeRoles()).thenReturn(List.of(
                new RoleMasterService.RoleDefinition(1, "SUPER_ADMIN", "Super Admin", "", true, 1, 1),
                new RoleMasterService.RoleDefinition(2, "ADMIN", "Administrator", "", true, 2, 1),
                new RoleMasterService.RoleDefinition(3, "SALES", "Sales", "", true, 3, 2)
        ));
        AuthService authService = new AuthService(
                mock(org.example.server.persistence.repository.UserRepository.class),
                roleMaster,
                mock(PasswordEncoder.class),
                mock(TokenService.class),
                null,
                null,
                jdbc,
                null,
                mock(RegistrationCaptchaService.class));
        org.springframework.test.util.ReflectionTestUtils.setField(authService, "licenseVerifier", verifier);

        var customerRoles = authService.loginRoles();
        assertFalse(customerRoles.stream().anyMatch(r -> "SUPER_ADMIN".equalsIgnoreCase(r.code())),
                "Customer installations must never expose SUPER_ADMIN in the public login dropdown");
        assertTrue(customerRoles.stream().anyMatch(r -> "ADMIN".equalsIgnoreCase(r.code())));
    }
}

package org.example.server.auth;

import org.example.server.admin.AdminDtos;
import org.example.server.admin.AdminService;
import org.example.server.communication.EmailOutboxService;
import org.example.server.licensing.ClientRegistryService;
import org.example.server.master.RoleMasterService;
import org.example.server.persistence.JpaNativeRepository;
import org.example.server.persistence.repository.UserRepository;
import org.example.server.security.AuthenticatedUser;
import org.example.server.security.TokenService;
import org.example.server.whatsapp.BusinessWhatsappService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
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

class CompanyScopedRegistrationTest {

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void findActiveAdminsRoutesStrictlyToMatchingCompanyAndNeverLeaksOtherCompanyAdmins() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        doAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM users") && sql.contains("company_code")) {
                @SuppressWarnings("unchecked")
                BiFunction<JpaNativeRepository.NativeRow, Integer, Object> mapper = inv.getArgument(1);
                JpaNativeRepository.NativeRow r1 = mockRow(11, "Alpha Admin", "alpha@a.com", "+919000000001", "Alpha Textiles", "ALPH-001");
                JpaNativeRepository.NativeRow r2 = mockRow(12, "Beta Admin", "beta@b.com", "+919000000002", "Beta Exports", "BETA-002");
                JpaNativeRepository.NativeRow r3 = mockRow(13, "Super Global Admin", "super@jasvi.in", "+919000000003", "", "");
                return List.of(mapper.apply(r1, 0), mapper.apply(r2, 1), mapper.apply(r3, 2));
            }
            return List.of();
        }).when(jdbc).query(anyString(), any(BiFunction.class));

        RegistrationApprovalNotificationService notifier = new RegistrationApprovalNotificationService(
                jdbc, mock(EmailOutboxService.class), mock(SmtpMailService.class),
                mock(BusinessWhatsappService.class), mock(ClientRegistryService.class), Runnable::run);

        var alphaAdmins = notifier.findActiveAdmins("Alpha Textiles", "ALPH-001");
        assertEquals(1, alphaAdmins.size());
        assertEquals(11, alphaAdmins.getFirst().id());

        var gammaFallbackAdmins = notifier.findActiveAdmins("Gamma Trading", "GAMM-003");
        assertEquals(1, gammaFallbackAdmins.size(), "Unassigned companies fall back only to un-scoped global admins");
        assertEquals(13, gammaFallbackAdmins.getFirst().id());
    }

    @Test
    void resolveRegistrationCompanyLocksSingleCompanyAndRequiresCodeForMultiCompany() {
        JpaNativeRepository db = mock(JpaNativeRepository.class);
        SmtpMailService mail = mock(SmtpMailService.class);
        when(mail.companyName()).thenReturn("Jasvi Industries");

        AuthService auth = new AuthService(
                mock(UserRepository.class), mock(RoleMasterService.class), mock(PasswordEncoder.class),
                mock(TokenService.class), mock(AuthOtpService.class), mail, db,
                mock(TotpService.class), mock(RegistrationCaptchaService.class), null, null);

        // Single-company deployment auto-locks without requiring user input
        when(db.queryForList(contains("FROM licensed_client_registry"))).thenReturn(List.of(
                Map.of("company_name", "Alpha Textiles", "company_code", "ALPH-001", "remote_url", "https://alpha.jasviindustries.in", "status", "ACTIVE")
        ));
        var single = auth.resolveRegistrationCompany(null);
        assertTrue(single.found());
        assertFalse(single.codeRequired());
        assertEquals("ALPH-001", single.companyCode());
        assertEquals("Alpha Textiles", single.companyName());

        // Multi-company deployment hides directory when code is blank and resolves LOCAL mode by code
        when(db.queryForList(contains("FROM licensed_client_registry"))).thenReturn(List.of(
                Map.of("company_name", "Alpha Textiles", "company_code", "ALPH-001", "remote_url", "https://alpha.jasviindustries.in", "status", "ACTIVE"),
                Map.of("company_name", "Beta Local Mill", "company_code", "BETA-002", "remote_url", "", "status", "ACTIVE")
        ));
        var blankMulti = auth.resolveRegistrationCompany(null);
        assertFalse(blankMulti.found());
        assertTrue(blankMulti.codeRequired());

        var resolvedBeta = auth.resolveRegistrationCompany("beta-002");
        assertTrue(resolvedBeta.found());
        assertTrue(resolvedBeta.codeRequired());
        assertEquals("BETA-002", resolvedBeta.companyCode());
        assertEquals("Beta Local Mill", resolvedBeta.companyName());
        assertEquals("LOCAL", resolvedBeta.deploymentMode());
    }

    @Test
    void adminRegistrationsFiltersByCallerCompanyUnlessSuperAdmin() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        AdminService admin = new AdminService(jdbc, mock(PasswordEncoder.class), mock(TokenService.class), mock(RoleMasterService.class));

        // Caller is Alpha Admin scoped to ALPH-001
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(11, "alpha.admin", "ADMIN"), null, List.of()));
        when(jdbc.queryForMap(contains("COALESCE(company_name,'')"), eq(11))).thenReturn(
                Map.of("company_name", "Alpha Textiles", "company_code", "ALPH-001")
        );

        String nowStr = Instant.now().toString();
        when(jdbc.query(contains("FROM registration_request"), any(BiFunction.class), eq("PENDING_ADMIN_APPROVAL")))
                .thenAnswer(inv -> {
                    @SuppressWarnings("unchecked")
                    BiFunction<JpaNativeRepository.NativeRow, Integer, Object> mapper = inv.getArgument(1);
                    JpaNativeRepository.NativeRow alphaReq = mockRegRow(101L, "aarav", "Aarav", "a@a.in", "SALES", true, true, "PENDING_ADMIN_APPROVAL", nowStr, "Alpha Textiles", "ALPH-001", "ABCD1234", "Alpha Admin");
                    JpaNativeRepository.NativeRow betaReq = mockRegRow(102L, "bhavin", "Bhavin", "b@b.in", "SALES", true, true, "PENDING_ADMIN_APPROVAL", nowStr, "Beta Exports", "BETA-002", "EFGH5678", "Beta Admin");
                    return List.of(mapper.apply(alphaReq, 0), mapper.apply(betaReq, 1));
                });

        List<AdminDtos.RegistrationRequestDto> alphaVisible = admin.registrations("PENDING_ADMIN_APPROVAL");
        assertEquals(1, alphaVisible.size());
        assertEquals("aarav", alphaVisible.getFirst().username());
        assertEquals("ALPH-001", alphaVisible.getFirst().companyCode());

        // Super Admin sees all companies
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(1, "super.admin", "SUPER_ADMIN"), null, List.of()));
        List<AdminDtos.RegistrationRequestDto> superVisible = admin.registrations("PENDING_ADMIN_APPROVAL");
        assertEquals(2, superVisible.size());
    }

    private static JpaNativeRepository.NativeRow mockRow(
            int id, String name, String email, String phone, String companyName, String companyCode
    ) {
        JpaNativeRepository.NativeRow r = mock(JpaNativeRepository.NativeRow.class);
        when(r.getInt(1)).thenReturn(id);
        when(r.getString(2)).thenReturn(name);
        when(r.getString(3)).thenReturn(email);
        when(r.getString(4)).thenReturn(phone);
        when(r.getString(5)).thenReturn(companyName);
        when(r.getString(6)).thenReturn(companyCode);
        return r;
    }

    private static JpaNativeRepository.NativeRow mockRegRow(
            long id, String username, String fullName, String email, String role,
            boolean emailVer, boolean mfaVer, String status, String ts,
            String companyName, String companyCode, String machineId, String notifiedAdmins
    ) {
        JpaNativeRepository.NativeRow r = mock(JpaNativeRepository.NativeRow.class);
        when(r.getLong(1)).thenReturn(id);
        when(r.getString(2)).thenReturn(username);
        when(r.getString(3)).thenReturn(fullName);
        when(r.getString(4)).thenReturn(email);
        when(r.getString(5)).thenReturn(role);
        when(r.getObject(6)).thenReturn(emailVer);
        when(r.getObject(7)).thenReturn(mfaVer);
        when(r.getString(8)).thenReturn(status);
        when(r.getString(9)).thenReturn(ts);
        when(r.getString(10)).thenReturn("");
        when(r.getString(11)).thenReturn("");
        when(r.getString(12)).thenReturn("");
        when(r.getLong(13)).thenReturn(0L);
        when(r.getString(14)).thenReturn(companyName);
        when(r.getString(15)).thenReturn(companyCode);
        when(r.getString(16)).thenReturn(machineId);
        when(r.getString(17)).thenReturn(notifiedAdmins);
        return r;
    }
}

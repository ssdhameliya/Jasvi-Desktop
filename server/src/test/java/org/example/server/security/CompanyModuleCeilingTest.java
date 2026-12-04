package org.example.server.security;

import org.example.server.admin.AdminDtos;
import org.example.server.admin.AdminService;
import org.example.server.licensing.LicenseVerifierService;
import org.example.server.master.RoleMasterService;
import org.example.server.persistence.JpaNativeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CompanyModuleCeilingTest {

    @SuppressWarnings("unchecked")
    @Test
    void permissionAuthorityServiceEnforcesCompanyLicenseCeilingForAdminAndStaff() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        LicenseVerifierService verifier = mock(LicenseVerifierService.class);

        when(verifier.hasFeature("SALES")).thenReturn(true);
        when(verifier.hasFeature("USERS")).thenReturn(true);
        when(verifier.hasFeature("PURCHASE")).thenReturn(false);
        when(verifier.hasFeature("GENERAL_LEDGER")).thenReturn(false);

        when(jdbc.query(contains("rp.role_code,'')))='ADMIN'"), any(BiFunction.class)))
                .thenReturn(List.of(
                        new String[]{"SALES.VIEW", "SALES"},
                        new String[]{"PURCHASE.VIEW", "PURCHASE"},
                        new String[]{"GENERAL_LEDGER.VIEW", "GENERAL_LEDGER"},
                        new String[]{"USERS.VIEW", "USERS"}
                ));
        when(jdbc.query(contains("WHERE UPPER(TRIM(COALESCE(rp.role_code,'')))=?"), any(BiFunction.class), eq("SALES_USER")))
                .thenReturn(List.of(
                        new String[]{"SALES.VIEW", "SALES"},
                        new String[]{"PURCHASE.VIEW", "PURCHASE"}
                ));
        when(jdbc.query(eq("SELECT permission_key FROM permissions WHERE active=1 ORDER BY permission_key"), any(BiFunction.class)))
                .thenReturn(List.of("GENERAL_LEDGER.VIEW", "PURCHASE.VIEW", "SALES.VIEW", "USERS.VIEW"));

        PermissionAuthorityService auth = new PermissionAuthorityService(jdbc, verifier);

        List<String> adminKeys = auth.permissionKeys("ADMIN");
        assertEquals(List.of("SALES.VIEW", "USERS.VIEW"), adminKeys);

        List<String> staffKeys = auth.permissionKeys("SALES_USER");
        assertEquals(List.of("SALES.VIEW"), staffKeys);

        List<String> superKeys = auth.permissionKeys("SUPER_ADMIN");
        assertEquals(4, superKeys.size());
    }

    @SuppressWarnings("unchecked")
    @Test
    void adminServiceFiltersUnlicensedModulesAndStripsThemOnSave() {
        JpaNativeRepository jdbc = mock(JpaNativeRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        TokenService tokens = mock(TokenService.class);
        RoleMasterService roles = mock(RoleMasterService.class);
        LicenseVerifierService verifier = mock(LicenseVerifierService.class);

        when(verifier.hasFeature("PURCHASE")).thenReturn(true);
        when(verifier.hasFeature("SALES")).thenReturn(false);
        when(roles.requireActive("MANAGER")).thenReturn(new RoleMasterService.RoleDefinition(1, "MANAGER", "Manager", "", true, 1, 0L));

        when(jdbc.queryForObject(contains("SELECT row_version FROM role_permission_revision"), eq(Long.class), eq("MANAGER")))
                .thenReturn(1L);
        when(jdbc.query(contains("WHERE p.active=1 AND COALESCE(arp.allowed,1)=1"), any(BiFunction.class), eq("MANAGER")))
                .thenReturn(List.of(
                        new AdminDtos.PermissionDto(1L, "SALES", "VIEW", "View Sales", true),
                        new AdminDtos.PermissionDto(2L, "PURCHASE", "VIEW", "View Purchase", true)
                ));

        AdminService admin = new AdminService(jdbc, encoder, tokens, roles, "", null, verifier);
        AdminDtos.PermissionSetDto set = admin.permissionSet("MANAGER");
        assertEquals(1, set.permissions().size());
        assertEquals("PURCHASE", set.permissions().getFirst().module());

        when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM permissions WHERE active=1"), eq(Long.class), any(), any()))
                .thenReturn(2L);
        when(jdbc.queryForList(contains("SELECT id, module_name FROM permissions"), any(), any()))
                .thenReturn(List.of(
                        Map.of("id", 1L, "module_name", "SALES"),
                        Map.of("id", 2L, "module_name", "PURCHASE")
                ));

        admin.savePermissions(new AdminDtos.PermissionSaveRequest(
                "MANAGER",
                List.of(new AdminDtos.PermissionSave(1L, true), new AdminDtos.PermissionSave(2L, true)),
                1L
        ));

        verify(jdbc).update(contains("INSERT INTO role_permission"), eq("MANAGER"), eq(1L), eq(0));
        verify(jdbc).update(contains("INSERT INTO role_permission"), eq("MANAGER"), eq(2L), eq(1));
    }
}

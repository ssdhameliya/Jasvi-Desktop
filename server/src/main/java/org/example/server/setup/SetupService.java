package org.example.server.setup;

import org.example.server.licensing.ClientRegistryService;
import org.example.server.licensing.LicenseVerifierService;
import org.example.server.master.RoleMasterService;
import org.example.server.persistence.JpaNativeRepository;
import org.example.shared.licensing.HardwareFingerprintUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class SetupService {
    private final JpaNativeRepository jdbc;
    private final PasswordEncoder passwords;
    private final RoleMasterService roles;
    private final LicenseVerifierService licenseVerifier;
    private final ClientRegistryService clientRegistry;

    public SetupService(JpaNativeRepository jdbc, PasswordEncoder passwords, RoleMasterService roles) {
        this(jdbc, passwords, roles, null, null);
    }

    @Autowired
    public SetupService(JpaNativeRepository jdbc,
                        PasswordEncoder passwords,
                        RoleMasterService roles,
                        @Autowired(required = false) LicenseVerifierService licenseVerifier,
                        @Autowired(required = false) ClientRegistryService clientRegistry) {
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.roles = roles;
        this.licenseVerifier = licenseVerifier;
        this.clientRegistry = clientRegistry;
    }

    @Transactional(readOnly = true)
    public SetupDtos.SetupStatus status(){
        Long users=jdbc.queryForObject("SELECT COUNT(*) FROM users",Long.class);
        Long admins=jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE UPPER(role)='ADMIN' AND active=1",Long.class);
        long userCount=users==null?0:users, adminCount=admins==null?0:admins;
        boolean adminMissing = userCount == 0 || adminCount == 0;
        boolean workspaceFlag = "true".equalsIgnoreCase(readSetting("setup.workspace_initialized"))
                || "true".equalsIgnoreCase(readSetting("setup.completed"));
        boolean hasCompany = !readSetting("company.name").isBlank();
        boolean workspaceInitialized = workspaceFlag || (!adminMissing && hasCompany);
        boolean requiresWorkspaceSetup = !workspaceInitialized && adminMissing;
        return new SetupDtos.SetupStatus(adminMissing, userCount, adminCount, workspaceInitialized, requiresWorkspaceSetup, adminMissing);
    }

    @Transactional
    public SetupDtos.BootstrapResponse initializeWorkspace(SetupDtos.WorkspaceInitRequest r) {
        if (r == null || blank(r.companyName())) {
            throw new IllegalArgumentException("Company name is required to initialize workspace.");
        }
        try {
            jdbc.query("SELECT pg_advisory_xact_lock(?)", (row, index) -> row.getObject(1), 51018002L);
        } catch (RuntimeException ignored) {}
        long adminCount = 0L;
        try {
            List<Long> counts = jdbc.query(
                    "SELECT COUNT(*) FROM users WHERE UPPER(TRIM(COALESCE(role,'')))='ADMIN' AND active=1",
                    (rs, i) -> rs.getLong(1));
            if (counts != null && !counts.isEmpty() && counts.getFirst() != null) {
                adminCount = counts.getFirst();
            }
        } catch (RuntimeException ignored) {}
        boolean setupCompleted = "true".equalsIgnoreCase(readSetting("setup.completed"));
        if ((adminCount > 0 || setupCompleted) && !isAuthenticatedAdmin()) {
            throw new IllegalStateException("Initial setup has already been completed. Sign in as Administrator to modify company settings.");
        }
        String company = r.companyName().trim();
        setting("company.name", company);
        setting("company.phone", r.phone());
        setting("company.email", r.companyEmail());
        setting("company.gstin", r.gstin());
        setting("company.address", r.address());
        setting("setup.workspace_initialized", "true");
        if (adminCount == 0 && !setupCompleted) {
            purgeSeededHqPlaceholderIfNonHq(company);
        }
        return new SetupDtos.BootstrapResponse(true, "WORKSPACE_READY");
    }

    @Transactional
    public SetupDtos.BootstrapResponse bootstrap(SetupDtos.BootstrapRequest r){
        if(r==null || blank(r.companyName()) || blank(r.adminUsername()) || r.adminPassword()==null || r.adminPassword().length()<8
                || !r.adminPassword().matches(".*[A-Za-z].*") || !r.adminPassword().matches(".*[0-9].*"))
            throw new IllegalArgumentException("Company, administrator username and an 8+ character password with a letter and number are required");
        String company = r.companyName().trim();
        purgeSeededHqPlaceholderIfNonHq(company);
        if (licenseVerifier != null) {
            LicenseVerifierService.LicenseStatus licenseStatus = licenseVerifier.checkLicense();
            if (licenseStatus == null || !licenseStatus.isWriteAllowed()) {
                throw new IllegalStateException(
                        "An active license is required before creating the primary Administrator account. " +
                        "Please purchase and activate your terminal license from the Login screen first.");
            }
        }
        roles.requireActive("ADMIN");
        jdbc.query("SELECT pg_advisory_xact_lock(?)",(row,index)->row.getObject(1),51018002L);
        Long adminCount=jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE UPPER(TRIM(COALESCE(role,'')))='ADMIN' AND active=1",Long.class);
        if(adminCount!=null && adminCount>0) throw new IllegalStateException("Initial setup has already been completed");
        String username=r.adminUsername().trim();
        String email=nz(r.adminEmail());
        Long identityCount=jdbc.queryForObject("""
                SELECT COUNT(*) FROM users
                WHERE LOWER(TRIM(username))=LOWER(TRIM(?))
                   OR (?<>'' AND LOWER(TRIM(COALESCE(email,'')))=LOWER(TRIM(?)))
                """,Long.class,username,email,email);
        if(identityCount!=null&&identityCount>0)
            throw new IllegalStateException("The requested administrator username or email is already in use");
        jdbc.update("INSERT INTO users(username,password,full_name,role,role_id,email,active,access_level,locked,failed_attempts,mfa_enabled,approval_status,row_version) VALUES(?,?,?,?,NULL,?,1,'ADMIN',0,0,0,'APPROVED',0)",
                username, passwords.encode(r.adminPassword()), nz(r.adminName()), "ADMIN", email);
        setting("company.name", company); setting("company.phone",r.phone()); setting("company.email",r.companyEmail());
        setting("company.gstin",r.gstin()); setting("company.address",r.address());
        setting("setup.workspace_initialized", "true"); setting("setup.completed","true");
        if (clientRegistry != null) {
            Map<String, Object> notice = new LinkedHashMap<>();
            notice.put("companyName", company);
            notice.put("machineId", HardwareFingerprintUtil.getDisplayMachineId());
            notice.put("adminName", nz(r.adminName()));
            notice.put("adminUsername", username);
            notice.put("adminEmail", email);
            notice.put("phone", nz(r.phone()));
            notice.put("gstin", nz(r.gstin()));
            clientRegistry.notifyAdminBootstrap(notice, false);
        }
        return new SetupDtos.BootstrapResponse(true,"READY");
    }

    private void purgeSeededHqPlaceholderIfNonHq(String companyName) {
        if (companyName == null || companyName.isBlank()) {
            return;
        }
        if (ClientRegistryService.tryResolveConfiguredPrivateKey().isPresent()
                || (licenseVerifier != null && licenseVerifier.isAuthorizedHqCompany(companyName))) {
            return;
        }
        try {
            jdbc.update("DELETE FROM app_license WHERE license_key = 'JASVI-GOLD-628898' OR UPPER(TRIM(machine_hash)) = 'AUTO_BIND_HOST'");
            jdbc.update("DELETE FROM licensed_client_registry WHERE UPPER(TRIM(machine_id)) = 'AUTO_BIND_HOST'");
            if (licenseVerifier != null) {
                licenseVerifier.invalidateCache();
            }
        } catch (Exception ignored) {}
    }

    private String readSetting(String key) {
        try {
            List<String> rows = jdbc.query(
                    "SELECT setting_value FROM application_setting WHERE setting_key = ?",
                    (rs, i) -> rs.getString(1),
                    key
            );
            return rows.isEmpty() || rows.getFirst() == null ? "" : rows.getFirst().trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    private void setting(String k,String v){ jdbc.update("INSERT INTO application_setting(setting_key,setting_value) VALUES(?,?) ON CONFLICT (setting_key) DO UPDATE SET setting_value=EXCLUDED.setting_value",k,nz(v)); }

    private static boolean isAuthenticatedAdmin() {
        var ctx = org.springframework.security.core.context.SecurityContextHolder.getContext();
        var auth = ctx == null ? null : ctx.getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof org.springframework.security.authentication.AnonymousAuthenticationToken) {
            return false;
        }
        return auth.getAuthorities().stream().anyMatch(a ->
                "ROLE_ADMIN".equalsIgnoreCase(a.getAuthority()) || "ROLE_SUPER_ADMIN".equalsIgnoreCase(a.getAuthority()));
    }

    private static boolean blank(String v){return v==null||v.isBlank();} private static String nz(String v){return v==null?"":v.trim();}
}

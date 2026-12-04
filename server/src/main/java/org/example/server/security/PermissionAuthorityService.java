package org.example.server.security;

import org.example.server.licensing.LicenseVerifierService;
import org.example.server.persistence.JpaNativeRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

/** Resolves the saved Permission Matrix into Spring Security authorities, bounded by company license entitlements. */
@Service
public class PermissionAuthorityService {
    public record EffectivePermissionView(String module, String action, String description) {}

    private final JpaNativeRepository jdbc;
    private final LicenseVerifierService licenseVerifier;

    public PermissionAuthorityService(JpaNativeRepository jdbc) {
        this(jdbc, null);
    }

    @Autowired
    public PermissionAuthorityService(JpaNativeRepository jdbc,
                                      @Autowired(required = false) LicenseVerifierService licenseVerifier) {
        this.jdbc = jdbc;
        this.licenseVerifier = licenseVerifier;
    }

    private boolean isModuleLicensed(String module) {
        return licenseVerifier == null || licenseVerifier.hasFeature(module);
    }

    @Transactional(readOnly = true)
    public List<String> permissionKeys(String role) {
        String code = role == null ? "" : role.trim().toUpperCase(Locale.ROOT);
        if (code.isBlank()) return List.of();
        if ("SUPER_ADMIN".equals(code)) {
            return jdbc.query("SELECT permission_key FROM permissions WHERE active=1 ORDER BY permission_key",
                    (row, index) -> row.getString(1));
        }
        if ("ADMIN".equals(code) || "ADMINISTRATOR".equals(code)) {
            return jdbc.query("SELECT p.permission_key, p.module_name FROM permissions p LEFT JOIN role_permission rp ON rp.permission_id=p.id " +
                            "AND UPPER(TRIM(COALESCE(rp.role_code,'')))='ADMIN' WHERE p.active=1 AND COALESCE(rp.allowed,1)=1 ORDER BY p.permission_key",
                    (row, index) -> new String[]{row.getString(1), row.getString(2)})
                    .stream()
                    .filter(pair -> isModuleLicensed(pair[1]))
                    .map(pair -> pair[0])
                    .toList();
        }
        return jdbc.query("SELECT p.permission_key, p.module_name FROM role_permission rp JOIN permissions p ON p.id=rp.permission_id " +
                        "LEFT JOIN role_permission arp ON arp.permission_id=p.id AND UPPER(TRIM(COALESCE(arp.role_code,'')))='ADMIN' " +
                        "WHERE UPPER(TRIM(COALESCE(rp.role_code,'')))=? AND p.active=1 AND COALESCE(rp.allowed,0)=1 AND COALESCE(arp.allowed,1)=1 ORDER BY p.permission_key",
                (row, index) -> new String[]{row.getString(1), row.getString(2)}, code)
                .stream()
                .filter(pair -> isModuleLicensed(pair[1]))
                .map(pair -> pair[0])
                .toList();
    }

    @Transactional(readOnly = true)
    public List<EffectivePermissionView> effectivePermissions(String role) {
        String code = role == null ? "" : role.trim().toUpperCase(Locale.ROOT);
        if (code.isBlank()) return List.of();
        if ("SUPER_ADMIN".equals(code)) {
            return jdbc.query("SELECT module_name,action_name,COALESCE(description,'') FROM permissions WHERE active=1 ORDER BY module_name,action_name",
                    (row, index) -> new EffectivePermissionView(row.getString(1), row.getString(2), row.getString(3)));
        }
        if ("ADMIN".equals(code) || "ADMINISTRATOR".equals(code)) {
            return jdbc.query("SELECT p.module_name,p.action_name,COALESCE(p.description,'') FROM permissions p LEFT JOIN role_permission rp ON rp.permission_id=p.id " +
                            "AND UPPER(TRIM(COALESCE(rp.role_code,'')))='ADMIN' WHERE p.active=1 AND COALESCE(rp.allowed,1)=1 ORDER BY p.module_name,p.action_name",
                    (row, index) -> new EffectivePermissionView(row.getString(1), row.getString(2), row.getString(3)))
                    .stream()
                    .filter(v -> isModuleLicensed(v.module()))
                    .toList();
        }
        return jdbc.query("SELECT p.module_name,p.action_name,COALESCE(p.description,'') FROM role_permission rp JOIN permissions p ON p.id=rp.permission_id " +
                        "LEFT JOIN role_permission arp ON arp.permission_id=p.id AND UPPER(TRIM(COALESCE(arp.role_code,'')))='ADMIN' " +
                        "WHERE UPPER(TRIM(COALESCE(rp.role_code,'')))=? AND p.active=1 AND COALESCE(rp.allowed,0)=1 AND COALESCE(arp.allowed,1)=1 ORDER BY p.module_name,p.action_name",
                (row, index) -> new EffectivePermissionView(row.getString(1), row.getString(2), row.getString(3)), code)
                .stream()
                .filter(v -> isModuleLicensed(v.module()))
                .toList();
    }

}

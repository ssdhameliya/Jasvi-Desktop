package org.example.server.licensing;

import org.example.server.persistence.JpaNativeRepository;
import org.example.shared.licensing.Ed25519CryptoUtil;
import org.example.shared.licensing.HardwareFingerprintUtil;
import org.example.shared.licensing.LicensePayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAccessor;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class LicenseVerifierService {

    private static final Logger log = LoggerFactory.getLogger(LicenseVerifierService.class);

    public enum Status {
        ACTIVE,
        EXPIRING_SOON,
        EXPIRED,
        CLOCK_TAMPERED,
        MACHINE_MISMATCH,
        INVALID_SIGNATURE,
        UNLICENSED
    }

    public record LicenseStatus(
            Status status,
            String licenseKey,
            String companyName,
            String machineId,
            String currentMachineId,
            String tier,
            Instant validUntil,
            long daysRemaining,
            boolean isWriteAllowed,
            String message,
            List<String> features
    ) {
        public LicenseStatus(Status status, String licenseKey, String companyName, String machineId,
                             String currentMachineId, String tier, Instant validUntil, long daysRemaining,
                             boolean isWriteAllowed, String message) {
            this(status, licenseKey, companyName, machineId, currentMachineId, tier, validUntil, daysRemaining, isWriteAllowed, message, List.of());
        }
    }

    private static final long CACHE_TTL_MS = 60_000L;

    private final JpaNativeRepository jdbc;
    private final boolean bypassInDev;
    private final TransactionTemplate requiresNewTx;
    private final AtomicReference<LicenseStatus> cachedStatus = new AtomicReference<>();
    private volatile long cachedAtMillis = 0L;

    public LicenseVerifierService(
            JpaNativeRepository jdbc,
            PlatformTransactionManager transactionManager,
            @Value("${jasvi.licensing.bypass:false}") boolean bypassInDev
    ) {
        this.jdbc = jdbc;
        this.bypassInDev = bypassInDev;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        HardwareFingerprintUtil.prewarmAsync();
    }

    public void invalidateCache() {
        cachedStatus.set(null);
        cachedAtMillis = 0L;
    }

    @Transactional
    public LicenseStatus checkLicense() {
        long nowMs = System.currentTimeMillis();
        LicenseStatus existing = cachedStatus.get();
        if (existing != null && (nowMs - cachedAtMillis) < CACHE_TTL_MS) {
            return existing;
        }
        LicenseStatus computed = computeLicenseStatus();
        cachedStatus.set(computed);
        cachedAtMillis = nowMs;
        return computed;
    }

    private LicenseStatus computeLicenseStatus() {
        if (bypassInDev) {
            return new LicenseStatus(
                    Status.ACTIVE,
                    "DEV-BYPASS-ACTIVE",
                    "Jasvi Development Workspace",
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    "GOLD",
                    Instant.now().plus(365, ChronoUnit.DAYS),
                    365,
                    true,
                    "Development bypass active",
                    fallbackTierFeatures("PLATINUM")
            );
        }

        // Check Anti-Clock Tampering Guard
        if (isClockTampered()) {
            return new LicenseStatus(
                    Status.CLOCK_TAMPERED,
                    "TAMPER-DETECTED",
                    "N/A",
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    "NONE",
                    Instant.now(),
                    0,
                    false,
                    "System clock has been set backward! Please correct your computer date and time."
            );
        }

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT license_key, company_name, machine_hash, tier, valid_from, valid_until, " +
                        "grace_period_days, max_users, features, signature, canonical_payload, status " +
                        "FROM app_license ORDER BY id DESC LIMIT 1"
        );

        if (rows.isEmpty()) {
            return new LicenseStatus(
                    Status.UNLICENSED,
                    "UNLICENSED",
                    resolveConfiguredCompanyName(),
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    "NONE",
                    Instant.now(),
                    0,
                    false,
                    "No active license found for this computer. Submit a license request or apply an approved license file.",
                    List.of()
            );
        }

        Map<String, Object> row = rows.getFirst();
        String licenseKey = String.valueOf(row.get("license_key"));
        String companyName = String.valueOf(row.get("company_name"));
        String machineHash = String.valueOf(row.get("machine_hash"));
        String tier = String.valueOf(row.get("tier"));
        String signature = String.valueOf(row.get("signature"));
        String canonicalPayload = String.valueOf(row.get("canonical_payload"));
        Instant validUntil = toInstant(row.get("valid_until"));
        int gracePeriodDays = row.get("grace_period_days") instanceof Number n ? n.intValue() : 14;
        List<String> rawFeatures = parseFeatures(row.get("features"));
        if (rawFeatures.isEmpty() || (isHqCompanyContext() && rawFeatures.size() <= 3 && rawFeatures.contains("GST_INVOICE"))) {
            rawFeatures = resolveClientOrTierFeatures(companyName, tier);
        }
        List<String> features = List.copyOf(org.example.shared.PermissionCatalog.expandFeatureTokens(rawFeatures));

        // 1. Cryptographic Signature Verification
        boolean sigValid = Ed25519CryptoUtil.verifyStringWithEmbeddedKey(canonicalPayload, signature);
        if (!sigValid) {
            Optional<LicenseStatus> recovered = tryHqAutoBindActiveStatus(
                    licenseKey, companyName, machineHash, tier, validUntil, gracePeriodDays, features);
            if (recovered.isPresent()) {
                return recovered.get();
            }
            log.error("[LicenseVerifier] Cryptographic signature check FAILED for key: {}", licenseKey);
            return new LicenseStatus(
                    Status.INVALID_SIGNATURE,
                    licenseKey,
                    companyName,
                    "INVALID",
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    tier,
                    validUntil,
                    0,
                    false,
                    "License file signature is corrupted or has been tampered with."
            );
        }

        // 2. Machine Hardware Fingerprint Verification
        if (!isMachineMatch(machineHash)) {
            Optional<LicenseStatus> recovered = tryHqAutoBindActiveStatus(
                    licenseKey, companyName, machineHash, tier, validUntil, gracePeriodDays, features);
            if (recovered.isPresent()) {
                return recovered.get();
            }

            log.warn("[LicenseVerifier] Machine mismatch. Expected {}, Current {}", machineHash, HardwareFingerprintUtil.getMachineHash());
            return new LicenseStatus(
                    Status.MACHINE_MISMATCH,
                    licenseKey,
                    companyName,
                    formatDisplayId(machineHash),
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    tier,
                    validUntil,
                    0,
                    false,
                    "This license is locked to another computer. Machine ID mismatch."
            );
        }

        if ("AUTO_BIND_HOST".equalsIgnoreCase(machineHash) && !isHqCompanyContext()) {
            return new LicenseStatus(
                    Status.UNLICENSED,
                    "UNLICENSED",
                    resolveConfiguredCompanyName(),
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    "NONE",
                    Instant.now(),
                    0,
                    false,
                    "Active license required for " + resolveConfiguredCompanyName() + ". Submit a purchase request or apply an approved license file.",
                    List.of()
            );
        }

        // 3. Expiration Check with Grace Period
        Instant now = Instant.now();
        long daysRemaining = ChronoUnit.DAYS.between(now, validUntil);
        Instant finalDeadline = validUntil.plus(gracePeriodDays, ChronoUnit.DAYS);

        if (now.isAfter(finalDeadline)) {
            return new LicenseStatus(
                    Status.EXPIRED,
                    licenseKey,
                    companyName,
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    tier,
                    validUntil,
                    daysRemaining,
                    false,
                    "License expired. Please renew to continue creating invoices."
            );
        }

        if (daysRemaining <= 14) {
            return new LicenseStatus(
                    Status.EXPIRING_SOON,
                    licenseKey,
                    companyName,
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    HardwareFingerprintUtil.getDisplayMachineId(),
                    tier,
                    validUntil,
                    daysRemaining,
                    true,
                    "Your license expires in " + Math.max(0, daysRemaining) + " days. Please renew.",
                    features
            );
        }

        return new LicenseStatus(
                Status.ACTIVE,
                licenseKey,
                companyName,
                HardwareFingerprintUtil.getDisplayMachineId(),
                HardwareFingerprintUtil.getDisplayMachineId(),
                tier,
                validUntil,
                daysRemaining,
                true,
                "License is active and valid.",
                features
        );
    }

    public boolean hasFeature(String featureTag) {
        if (bypassInDev) return true;
        if (featureTag == null || featureTag.isBlank()) return true;
        String wanted = featureTag.trim().toUpperCase(Locale.ROOT);
        if (org.example.shared.PermissionCatalog.isAlwaysAccessibleModule(wanted)) return true;
        LicenseStatus status = checkLicense();
        if (!status.isWriteAllowed()) {
            return false;
        }
        Set<String> active = (status.features() == null || status.features().isEmpty())
                ? org.example.shared.PermissionCatalog.expandFeatureTokens(resolveTierFeatures(status.tier()))
                : org.example.shared.PermissionCatalog.expandFeatureTokens(status.features());
        return active.contains(wanted);
    }

    public List<String> resolveClientOrTierFeatures(String companyName, String tier) {
        if (companyName != null && !companyName.isBlank()) {
            try {
                List<String> clientRows = jdbc.query(
                        "SELECT features FROM licensed_client_registry WHERE UPPER(TRIM(company_name)) = ? LIMIT 1",
                        (rs, rowNum) -> rs.getString("features"),
                        companyName.trim().toUpperCase(Locale.ROOT)
                );
                if (!clientRows.isEmpty() && clientRows.getFirst() != null && !clientRows.getFirst().isBlank()) {
                    List<String> parsed = parseFeatures(clientRows.getFirst());
                    if (!parsed.isEmpty()) return List.copyOf(org.example.shared.PermissionCatalog.expandFeatureTokens(parsed));
                }
            } catch (Exception ignored) {}
        }
        return resolveTierFeatures(tier);
    }

    public List<String> resolveTierFeatures(String tier) {
        String t = tier == null ? "GOLD" : tier.trim().toUpperCase(Locale.ROOT);
        try {
            List<String> rows = jdbc.query(
                    "SELECT features FROM licensing_plan WHERE UPPER(TRIM(tier_code)) = ? AND is_active = 1 LIMIT 1",
                    (rs, rowNum) -> rs.getString("features"),
                    t
            );
            if (!rows.isEmpty() && rows.getFirst() != null && !rows.getFirst().isBlank()) {
                List<String> parsed = parseFeatures(rows.getFirst());
                if (!parsed.isEmpty()) return List.copyOf(org.example.shared.PermissionCatalog.expandFeatureTokens(parsed));
            }
        } catch (Exception ignored) {}
        return fallbackTierFeatures(t);
    }

    public static List<String> fallbackTierFeatures(String tier) {
        List<String> all = new ArrayList<>();
        for (var m : org.example.shared.PermissionCatalog.subscriptionModules()) {
            all.add(m.key());
        }
        return List.copyOf(org.example.shared.PermissionCatalog.expandFeatureTokens(all));
    }

    public static List<String> parseFeatures(Object obj) {
        if (obj == null) return Collections.emptyList();
        String str = String.valueOf(obj).trim();
        if (str.isEmpty()) return Collections.emptyList();
        if (str.startsWith("[") && str.endsWith("]")) {
            str = str.substring(1, str.length() - 1);
        }
        String[] parts = str.split("[,;\\s]+");
        List<String> list = new ArrayList<>();
        for (String p : parts) {
            String cleaned = p.replace("\"", "").replace("'", "").trim().toUpperCase(Locale.ROOT);
            if (!cleaned.isEmpty()) list.add(cleaned);
        }
        return Collections.unmodifiableList(list);
    }

    @Transactional
    public boolean activateLicense(LicensePayload payload, String signature) {
        String canonical = payload.toCanonicalString();
        boolean valid = Ed25519CryptoUtil.verifyStringWithEmbeddedKey(canonical, signature);
        if (!valid) {
            throw new IllegalArgumentException("Invalid cryptographic signature on license payload.");
        }

        if (!isMachineMatch(payload.machineHash())) {
            if (isHqAutoBindEligible(payload.companyName(), payload.machineHash())) {
                log.info("[LicenseVerifier] Auto-binding anchor HQ license to host machine during activation: {}", HardwareFingerprintUtil.getDisplayMachineId());
                try {
                    autoBindHostMachine(payload.licenseKey(), payload.companyName(), payload.tier(), payload.validUntil(), payload.gracePeriodDays());
                    invalidateCache();
                    return true;
                } catch (Exception ex) {
                    log.warn("[LicenseVerifier] Auto-bind error during activation: {}", ex.getMessage());
                }
            }
            throw new IllegalArgumentException(
                    "Hardware mismatch: License is locked to machine ID " + formatDisplayId(payload.machineHash()) +
                    ", but this computer's machine ID is " + HardwareFingerprintUtil.getDisplayMachineId() +
                    ". Please generate or request a license matching this computer's Machine ID."
            );
        }

        if ("AUTO_BIND_HOST".equalsIgnoreCase(payload.machineHash()) && !isHqCompanyContext()) {
            throw new IllegalArgumentException(
                    "Placeholder HQ licenses cannot be activated for " + resolveConfiguredCompanyName() +
                    ". Please activate a machine-bound license for Terminal ID " + HardwareFingerprintUtil.getDisplayMachineId() + "."
            );
        }

        // Prevent replaying revoked/blocked keys or downgrading/shortening an active license over an unauthenticated endpoint
        try {
            List<Map<String, Object>> regRows = jdbc.queryForList(
                    "SELECT status FROM licensed_client_registry WHERE UPPER(REPLACE(machine_id, '-', '')) = UPPER(REPLACE(?, '-', '')) ORDER BY id DESC LIMIT 1",
                    payload.machineHash());
            if (!regRows.isEmpty()) {
                String regStatus = String.valueOf(regRows.getFirst().getOrDefault("status", "")).trim().toUpperCase(Locale.ROOT);
                if ("BLOCKED".equals(regStatus) || "REVOKED".equals(regStatus)) {
                    throw new IllegalArgumentException("This license key or workstation has been revoked/blocked by administrator.");
                }
            }
            List<Map<String, Object>> appRows = jdbc.queryForList(
                    "SELECT status FROM app_license WHERE license_key = ? ORDER BY id DESC LIMIT 1",
                    payload.licenseKey());
            if (!appRows.isEmpty()) {
                String appStatus = String.valueOf(appRows.getFirst().getOrDefault("status", "")).trim().toUpperCase(Locale.ROOT);
                if ("BLOCKED".equals(appStatus) || "REVOKED".equals(appStatus)) {
                    throw new IllegalArgumentException("This license key or workstation has been revoked/blocked by administrator.");
                }
            }
            if (payload.validUntil() != null && payload.validUntil().isBefore(Instant.now().minus(payload.gracePeriodDays(), ChronoUnit.DAYS))) {
                throw new IllegalArgumentException("Expired license payloads cannot be activated.");
            }
        } catch (IllegalArgumentException iae) {
            throw iae;
        } catch (Exception ignored) {}

        jdbc.update(
                "INSERT INTO app_license (license_key, company_name, machine_hash, tier, valid_from, valid_until, " +
                        "grace_period_days, max_users, features, signature, canonical_payload, last_verified_at, status) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, 'ACTIVE') " +
                        "ON CONFLICT (license_key) DO UPDATE SET " +
                        "company_name = EXCLUDED.company_name, " +
                        "machine_hash = EXCLUDED.machine_hash, " +
                        "tier = EXCLUDED.tier, " +
                        "valid_from = EXCLUDED.valid_from, " +
                        "valid_until = EXCLUDED.valid_until, " +
                        "grace_period_days = EXCLUDED.grace_period_days, " +
                        "max_users = EXCLUDED.max_users, " +
                        "features = EXCLUDED.features, " +
                        "signature = EXCLUDED.signature, " +
                        "canonical_payload = EXCLUDED.canonical_payload, " +
                        "last_verified_at = CURRENT_TIMESTAMP, " +
                        "status = 'ACTIVE'",
                payload.licenseKey(),
                payload.companyName(),
                payload.machineHash().toUpperCase(),
                payload.tier(),
                payload.validFrom(),
                payload.validUntil(),
                payload.gracePeriodDays(),
                payload.maxUsers(),
                String.join(",", payload.features()),
                signature,
                canonical
        );

        invalidateCache();
        return true;
    }

    private Optional<LicenseStatus> tryHqAutoBindActiveStatus(
            String licenseKey,
            String companyName,
            String machineHash,
            String tier,
            Instant validUntil,
            int gracePeriodDays,
            List<String> features
    ) {
        if (!isHqAutoBindEligible(companyName, machineHash)) {
            return Optional.empty();
        }
        if (validUntil != null && Instant.now().isAfter(validUntil.plus(gracePeriodDays, ChronoUnit.DAYS))) {
            return Optional.empty();
        }
        log.info("[LicenseVerifier] Attempting HQ license auto-bind/repair for host: {}", HardwareFingerprintUtil.getDisplayMachineId());
        if (!autoBindHostMachine(licenseKey, companyName, tier, validUntil, gracePeriodDays)) {
            return Optional.empty();
        }
        long remaining = validUntil != null ? Math.max(1, ChronoUnit.DAYS.between(Instant.now(), validUntil)) : 365;
        return Optional.of(new LicenseStatus(
                Status.ACTIVE,
                licenseKey,
                companyName,
                HardwareFingerprintUtil.getDisplayMachineId(),
                HardwareFingerprintUtil.getDisplayMachineId(),
                tier,
                validUntil,
                remaining,
                true,
                "License active and bound to this computer.",
                features
        ));
    }

    @Transactional
    public boolean autoBindHostMachine(String licenseKey, String companyName, String tier, Instant validUntil, int gracePeriodDays) {
        try {
            String currentMachineId = HardwareFingerprintUtil.getDisplayMachineId().replace("-", "").trim().toUpperCase(Locale.ROOT);
            int maxUsers = resolveExistingMaxUsers(licenseKey, companyName, tier);
            List<String> resolvedFeatures = resolveClientOrTierFeatures(companyName, tier);
            Instant effectiveFrom = Instant.now().minus(1, ChronoUnit.DAYS);
            Instant effectiveUntil = validUntil != null ? validUntil : Instant.now().plus(365, ChronoUnit.DAYS);
            LicensePayload payload = new LicensePayload(
                    licenseKey,
                    companyName,
                    currentMachineId,
                    tier,
                    effectiveFrom,
                    effectiveUntil,
                    gracePeriodDays,
                    maxUsers,
                    resolvedFeatures
            );
            Optional<String> optPrivKey = ClientRegistryService.tryResolveConfiguredPrivateKey();
            if (optPrivKey.isEmpty()) {
                log.warn("[LicenseVerifier] Skipping local HQ auto-bind signing because JASVI_LICENSE_PRIVATE_KEY / local signing key is not configured.");
                return false;
            }
            java.security.PrivateKey privateKey = Ed25519CryptoUtil.loadPrivateKey(optPrivKey.get());
            String sig = Ed25519CryptoUtil.signString(payload.toCanonicalString(), privateKey);

            requiresNewTx.executeWithoutResult(status -> {
                jdbc.update(
                        "UPDATE app_license SET machine_hash = ?, tier = ?, valid_from = ?, valid_until = ?, features = ?, signature = ?, canonical_payload = ?, " +
                                "last_verified_at = CURRENT_TIMESTAMP, status = 'ACTIVE' WHERE license_key = ?",
                        currentMachineId, tier, java.util.Date.from(effectiveFrom), java.util.Date.from(effectiveUntil),
                        String.join(",", resolvedFeatures), sig, payload.toCanonicalString(), licenseKey
                );
                jdbc.update(
                        "UPDATE licensed_client_registry SET machine_id = ?, status = 'ACTIVE' WHERE company_name = ?",
                        currentMachineId, companyName
                );
            });
            invalidateCache();
            return true;
        } catch (Exception e) {
            log.error("[LicenseVerifier] Could not auto-bind host: {}", e.getMessage(), e);
            return false;
        }
    }

    public boolean isMachineMatch(String machineHash) {
        if (machineHash == null || machineHash.isBlank()) return false;
        if ("AUTO_BIND_HOST".equalsIgnoreCase(machineHash.trim())) return true;
        String currentMachineHash = HardwareFingerprintUtil.getMachineHash().trim();
        String currentDisplayId = HardwareFingerprintUtil.getDisplayMachineId().replace("-", "").trim();
        String targetClean = machineHash.replace("-", "").trim();
        if (targetClean.length() < 16) return false;
        if (currentMachineHash.equalsIgnoreCase(machineHash.trim())
                || currentMachineHash.equalsIgnoreCase(targetClean)
                || currentDisplayId.equalsIgnoreCase(targetClean)) {
            return true;
        }
        return currentDisplayId.length() == 16
                && targetClean.length() >= 16
                && currentMachineHash.length() >= targetClean.length()
                && currentMachineHash.substring(0, targetClean.length()).equalsIgnoreCase(targetClean);
    }

    private int resolveExistingMaxUsers(String licenseKey, String companyName, String tier) {
        try {
            Integer existing = requiresNewTx.execute(status -> {
                if (licenseKey != null && !licenseKey.isBlank()) {
                    List<Integer> appRows = jdbc.query(
                            "SELECT max_users FROM app_license WHERE license_key = ? AND max_users > 0 LIMIT 1",
                            (rs, idx) -> rs.getInt(1), licenseKey);
                    if (!appRows.isEmpty()) return appRows.getFirst();
                }
                if (companyName != null && !companyName.isBlank()) {
                    List<Integer> regRows = jdbc.query(
                            "SELECT max_users FROM licensed_client_registry WHERE UPPER(TRIM(company_name)) = ? AND max_users > 0 ORDER BY id DESC LIMIT 1",
                            (rs, idx) -> rs.getInt(1), companyName.trim().toUpperCase(Locale.ROOT));
                    if (!regRows.isEmpty()) return regRows.getFirst();
                }
                if (tier != null && !tier.isBlank()) {
                    List<Integer> planRows = jdbc.query(
                            "SELECT max_users FROM licensing_plan WHERE UPPER(TRIM(tier_code)) = ? AND is_active = 1 LIMIT 1",
                            (rs, idx) -> rs.getInt(1), tier.trim().toUpperCase(Locale.ROOT));
                    if (!planRows.isEmpty()) return planRows.getFirst();
                }
                return null;
            });
            if (existing != null && existing > 0) return existing;
        } catch (Exception ignored) {}
        return 5;
    }

    private boolean isClockTampered() {
        try {
            String maxCreatedAt = requiresNewTx.execute(status -> jdbc.queryForObject(
                    "SELECT MAX(created_at) FROM sales_header", String.class
            ));
            if (maxCreatedAt != null && !maxCreatedAt.isBlank()) {
                try {
                    Instant maxInvoiceDate = Instant.parse(maxCreatedAt);
                    if (Instant.now().isBefore(maxInvoiceDate.minus(2, ChronoUnit.HOURS))) {
                        log.error("[LicenseVerifier] Clock tampering detected! Now: {}, MaxInvoice: {}", Instant.now(), maxInvoiceDate);
                        return true;
                    }
                } catch (Exception parseErr) {
                    // Ignore legacy date formats
                }
            }
        } catch (Exception ignored) {
            // If table does not exist or is empty
        }
        return false;
    }

    static Instant toInstant(Object obj) {
        if (obj == null) return Instant.now();
        if (obj instanceof Instant i) return i;
        if (obj instanceof java.util.Date d) return d.toInstant();
        if (obj instanceof ZonedDateTime zdt) return zdt.toInstant();
        if (obj instanceof OffsetDateTime odt) return odt.toInstant();
        if (obj instanceof LocalDateTime ldt) return ldt.atZone(ZoneId.systemDefault()).toInstant();
        if (obj instanceof LocalDate ld) return ld.atStartOfDay(ZoneId.systemDefault()).toInstant();
        if (obj instanceof Number num) return Instant.ofEpochMilli(num.longValue());
        if (obj instanceof String str) {
            String s = str.trim();
            if (s.isEmpty()) return Instant.now();
            try { return Instant.parse(s); } catch (Exception ignored) {}
            try { return OffsetDateTime.parse(s).toInstant(); } catch (Exception ignored) {}
            try { return LocalDateTime.parse(s.replace(' ', 'T')).atZone(ZoneId.systemDefault()).toInstant(); } catch (Exception ignored) {}
            try { return LocalDate.parse(s.substring(0, Math.min(10, s.length()))).atStartOfDay(ZoneId.systemDefault()).toInstant(); } catch (Exception ignored) {}
        }
        if (obj instanceof TemporalAccessor ta) {
            if (ta.isSupported(ChronoField.INSTANT_SECONDS)) {
                return Instant.from(ta);
            }
            if (ta.isSupported(ChronoField.EPOCH_DAY)) {
                return LocalDate.from(ta).atStartOfDay(ZoneId.systemDefault()).toInstant();
            }
        }
        return Instant.now();
    }

    private String resolveConfiguredCompanyName() {
        try {
            List<String> rows = jdbc.query(
                    "SELECT setting_value FROM application_setting WHERE setting_key = 'company.name' LIMIT 1",
                    (rs, idx) -> rs.getString(1)
            );
            if (!rows.isEmpty() && rows.getFirst() != null && !rows.getFirst().isBlank()) {
                return rows.getFirst().trim();
            }
        } catch (Exception ignored) {}
        return "Unregistered Workstation";
    }

    public boolean isHqCompanyContext() {
        if (isAuthorizedHqCompany(null)) {
            return true;
        }
        String configuredCompany;
        try {
            List<String> rows = jdbc.query(
                    "SELECT setting_value FROM application_setting WHERE setting_key = 'company.name' LIMIT 1",
                    (rs, idx) -> rs.getString(1)
            );
            if (rows == null || rows.isEmpty() || rows.getFirst() == null || rows.getFirst().isBlank()) {
                return true;
            }
            configuredCompany = rows.getFirst().trim();
        } catch (Exception ignored) {
            return true;
        }
        return matchesSuperAdminAccessLookup(configuredCompany, HardwareFingerprintUtil.getDisplayMachineId());
    }

    public boolean isAuthorizedHqCompany(String companyName) {
        if ("true".equalsIgnoreCase(Optional.ofNullable(System.getenv("JASVI_MASTER_HQ")).orElse("").trim())
                || Boolean.getBoolean("jasvi.master.hq")) {
            return true;
        }
        if (ClientRegistryService.tryResolveConfiguredPrivateKey().isPresent()) {
            return true;
        }
        if (companyName == null || companyName.isBlank()) {
            return false;
        }
        return matchesSuperAdminAccessLookup(companyName.trim(), HardwareFingerprintUtil.getDisplayMachineId());
    }

    private boolean matchesSuperAdminAccessLookup(String companyName, String machineId) {
        try {
            String targetCompany = companyName == null ? "" : companyName.trim().toUpperCase(Locale.ROOT);
            String targetMachine = machineId == null ? "" : machineId.replace("-", "").trim().toUpperCase(Locale.ROOT);
            List<Map<String, Object>> accessRows = jdbc.queryForList(
                    "SELECT lookup_value, description FROM lookup_master " +
                            "WHERE UPPER(REPLACE(TRIM(COALESCE(lookup_type,'')), '_', ' ')) IN ('SUPER ADMIN ACCESS', 'SUPERADMIN ACCESS') " +
                            "AND COALESCE(is_active, 1) = 1"
            );
            for (Map<String, Object> row : accessRows) {
                String allowedCompany = String.valueOf(row.getOrDefault("lookup_value", "")).trim().toUpperCase(Locale.ROOT);
                String allowedMachine = String.valueOf(row.getOrDefault("description", "")).replace("-", "").trim().toUpperCase(Locale.ROOT);
                boolean companyMatch = "*".equals(allowedCompany) || "ALL".equals(allowedCompany)
                        || (!targetCompany.isBlank() && allowedCompany.equals(targetCompany));
                boolean machineMatch = allowedMachine.isBlank() || "*".equals(allowedMachine)
                        || "ANY".equals(allowedMachine) || "ALL".equals(allowedMachine)
                        || (!targetMachine.isBlank() && allowedMachine.equals(targetMachine));
                if (companyMatch && machineMatch) {
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    @Transactional
    public LicenseStatus recoverOrIssueHqLicense(String requestedTier, int requestedDays) {
        if (!isHqCompanyContext()) {
            throw new SecurityException("Platform Owner Recovery is restricted to Master HQ instances.");
        }
        String cleanMachineId = HardwareFingerprintUtil.getDisplayMachineId().replace("-", "").trim().toUpperCase(Locale.ROOT);
        String tier = (requestedTier == null || requestedTier.isBlank()) ? "GOLD" : requestedTier.trim().toUpperCase(Locale.ROOT);
        int days = requestedDays <= 0 ? 365 : Math.min(requestedDays, 3650);
        String licenseKey = "JASVI-" + tier + "-" + (System.currentTimeMillis() % 1000000);
        String configuredCompany = resolveConfiguredCompanyName();
        String companyName = (configuredCompany == null || configuredCompany.isBlank() || "Unregistered Workstation".equals(configuredCompany))
                ? "Platform Master HQ" : configuredCompany;

        List<Map<String, Object>> existingRows = List.of();
        try {
            existingRows = jdbc.queryForList(
                    "SELECT license_key, company_name, tier FROM app_license ORDER BY id DESC LIMIT 1"
            );
        } catch (Exception ignored) {}
        if (!existingRows.isEmpty()) {
            Map<String, Object> row = existingRows.getFirst();
            if (companyName.equalsIgnoreCase(String.valueOf(row.getOrDefault("company_name", "")).trim())) {
                String existingKey = String.valueOf(row.getOrDefault("license_key", "")).trim();
                if (!existingKey.isBlank()) licenseKey = existingKey;
                String existingTier = String.valueOf(row.getOrDefault("tier", "")).trim();
                if ((requestedTier == null || requestedTier.isBlank()) && !existingTier.isBlank()) {
                    tier = existingTier.toUpperCase(Locale.ROOT);
                }
            }
        }

        int maxUsers = resolveExistingMaxUsers(licenseKey, companyName, tier);
        List<String> resolvedFeatures = resolveClientOrTierFeatures(companyName, tier);
        Instant effectiveFrom = Instant.now().minus(1, ChronoUnit.DAYS);
        Instant effectiveUntil = Instant.now().plus(days, ChronoUnit.DAYS);
        LicensePayload payload = new LicensePayload(
                licenseKey,
                companyName,
                cleanMachineId,
                tier,
                effectiveFrom,
                effectiveUntil,
                14,
                maxUsers,
                resolvedFeatures
        );
        String privKeyB64 = ClientRegistryService.resolveConfiguredPrivateKey();
        try {
            java.security.PrivateKey privateKey = Ed25519CryptoUtil.loadPrivateKey(privKeyB64);
            String sig = Ed25519CryptoUtil.signString(payload.toCanonicalString(), privateKey);
            activateLicense(payload, sig);
            invalidateCache();
            return checkLicense();
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Could not sign HQ license during owner recovery: " + e.getMessage(), e);
        }
    }

    private boolean isHqAutoBindEligible(String companyName, String machineHash) {
        if (!isHqCompanyContext()) {
            return false;
        }
        String configuredCompany = resolveConfiguredCompanyName();
        return (companyName != null && companyName.trim().equalsIgnoreCase(configuredCompany))
                || matchesSuperAdminAccessLookup(companyName, machineHash)
                || "AUTO_BIND_HOST".equalsIgnoreCase(machineHash);
    }

    private static String formatDisplayId(String hash) {
        if (hash == null) return "JASVI-UNASSIGNED";
        String clean = hash.replace("-", "").replaceAll("[^A-Fa-f0-9]", "");
        if (clean.length() < 16) return hash.trim().isEmpty() ? "JASVI-UNASSIGNED" : hash.trim();
        return String.format("%s-%s-%s-%s", clean.substring(0, 4), clean.substring(4, 8), clean.substring(8, 12), clean.substring(12, 16));
    }
}

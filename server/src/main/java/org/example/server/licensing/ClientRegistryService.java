package org.example.server.licensing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.shared.licensing.Ed25519CryptoUtil;
import org.example.shared.licensing.HardwareFingerprintUtil;
import org.example.shared.licensing.LicensePayload;
import org.example.server.persistence.JpaNativeRepository;
import org.example.server.whatsapp.BusinessWhatsappService;
import org.example.server.whatsapp.WahaDtos;
import org.example.server.auth.SmtpMailService;
import org.example.server.util.BusinessClock;
import org.example.shared.licensing.LicenseHeartbeatSigner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.time.*;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAccessor;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ClientRegistryService {

    private static final Logger log = LoggerFactory.getLogger(ClientRegistryService.class);

    private static volatile String springConfiguredWorkspacePath = "";
    private static volatile String springConfiguredPrivateKeyFile = "";

    public record SigningKeyDescriptor(boolean configured, String source, boolean editable, String storageHint) {}

    public static Optional<String> tryResolveConfiguredPrivateKey() {
        return tryResolveConfiguredPrivateKey(springConfiguredWorkspacePath, springConfiguredPrivateKeyFile)
                .map(ResolvedKey::privateKeyBase64);
    }

    private static final String MISSING_SIGNING_KEY_MSG =
            "JASVI_LICENSE_PRIVATE_KEY is not configured on this server. "
                    + "Open Client Registry -> Tab 3 (Subscription Plans & Commercial Settings) -> Commercial & Platform Security Settings (local), "
                    + "or set JASVI_LICENSE_PRIVATE_KEY (server env).";

    public static String resolveConfiguredPrivateKey() {
        return tryResolveConfiguredPrivateKey()
                .orElseThrow(() -> new IllegalStateException(MISSING_SIGNING_KEY_MSG));
    }

    static Optional<ResolvedKey> tryResolveConfiguredPrivateKey(String explicitWorkspace, String explicitKeyFile) {
        String envKey = System.getenv("JASVI_LICENSE_PRIVATE_KEY");
        if (envKey != null && !envKey.isBlank()) {
            return Optional.of(new ResolvedKey(normalizeBase64Key(envKey), "ENV"));
        }
        String propKey = System.getProperty("jasvi.license.private-key");
        if (propKey != null && !propKey.isBlank()) {
            return Optional.of(new ResolvedKey(normalizeBase64Key(propKey), "JVM_PROPERTY"));
        }
        for (String candidateFile : List.of(
                explicitKeyFile != null ? explicitKeyFile : "",
                Optional.ofNullable(System.getenv("JASVI_LICENSE_PRIVATE_KEY_FILE")).orElse(""),
                System.getProperty("jasvi.license.private-key-file", "")
        )) {
            if (!candidateFile.isBlank()) {
                Optional<String> loaded = readSigningKeyFile(java.nio.file.Path.of(candidateFile.trim()));
                if (loaded.isPresent()) {
                    return Optional.of(new ResolvedKey(loaded.get(), "KEY_FILE"));
                }
            }
        }
        java.nio.file.Path localFile = resolveWorkspaceSigningKeyPath(explicitWorkspace);
        if (localFile != null) {
            Optional<String> loaded = readSigningKeyFile(localFile);
            if (loaded.isPresent()) {
                return Optional.of(new ResolvedKey(loaded.get(), "LOCAL_FILE"));
            }
        }
        return Optional.empty();
    }

    private record ResolvedKey(String privateKeyBase64, String source) {}

    private static String normalizeBase64Key(String raw) {
        return raw == null ? "" : raw.replaceAll("\\s+", "").trim();
    }

    private static Optional<String> readSigningKeyFile(java.nio.file.Path path) {
        try {
            if (path == null || !java.nio.file.Files.isRegularFile(path)) return Optional.empty();
            String content = normalizeBase64Key(java.nio.file.Files.readString(path, StandardCharsets.UTF_8));
            return content.isBlank() ? Optional.empty() : Optional.of(content);
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    static java.nio.file.Path resolveWorkspaceSigningKeyPath(String explicitWorkspace) {
        for (String ws : List.of(
                explicitWorkspace != null ? explicitWorkspace : "",
                springConfiguredWorkspacePath != null ? springConfiguredWorkspacePath : "",
                System.getProperty("dse.workspace.path", ""),
                Optional.ofNullable(System.getenv("DSE_WORKSPACE_PATH")).orElse("")
        )) {
            if (!ws.isBlank()) {
                return java.nio.file.Path.of(ws.trim()).toAbsolutePath().normalize()
                        .resolve("Config")
                        .resolve("master-license-signing.key");
            }
        }
        for (String cfgFile : List.of(
                System.getProperty("dse.smtp.config-file", ""),
                Optional.ofNullable(System.getenv("DSE_SMTP_CONFIG_FILE")).orElse("")
        )) {
            if (!cfgFile.isBlank()) {
                java.nio.file.Path parent = java.nio.file.Path.of(cfgFile.trim()).toAbsolutePath().normalize().getParent();
                if (parent != null) {
                    return parent.resolve("master-license-signing.key");
                }
            }
        }
        return null;
    }

    @Value("${dse.workspace.path:}")
    void setConfiguredWorkspacePath(String workspacePath) {
        this.configuredWorkspacePath = workspacePath != null ? workspacePath.trim() : "";
        if (!this.configuredWorkspacePath.isBlank()) {
            springConfiguredWorkspacePath = this.configuredWorkspacePath;
        }
    }

    @Value("${jasvi.license.private-key-file:}")
    void setConfiguredPrivateKeyFile(String privateKeyFile) {
        this.configuredPrivateKeyFile = privateKeyFile != null ? privateKeyFile.trim() : "";
        if (!this.configuredPrivateKeyFile.isBlank()) {
            springConfiguredPrivateKeyFile = this.configuredPrivateKeyFile;
        }
    }

    private String configuredWorkspacePath = "";
    private String configuredPrivateKeyFile = "";

    @Value("${dse.deployment.environment:LOCAL}")
    private String deploymentEnv = "LOCAL";

    @Value("${dse.public-url.local:http://localhost:58080}")
    private String localPublicUrl = "http://localhost:58080";

    @Value("${dse.public-url.uat:https://api-uat.jasviindustries.in}")
    private String uatPublicUrl = "https://api-uat.jasviindustries.in";

    @Value("${dse.public-url.prod:https://erp.jasviindustries.in}")
    private String prodPublicUrl = "https://erp.jasviindustries.in";

    private final Map<String, Instant> rogueAlertDebounceMap = new ConcurrentHashMap<>();

    private final JpaNativeRepository jdbc;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final BusinessWhatsappService whatsappService;
    private final SmtpMailService mailService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.example.server.communication.EmailOutboxService emailOutboxService;

    @Autowired(required = false)
    private org.example.server.audit.AuditService auditService;

    @Autowired(required = false)
    private ObjectProvider<LicenseVerifierService> verifierProvider;

    @Autowired(required = false)
    private org.example.server.security.TokenService tokenService;

    private static final java.util.regex.Pattern VALID_MACHINE_ID_PATTERN = java.util.regex.Pattern.compile("^[A-Z0-9]{8,64}$");

    public static boolean isValidMachineId(String raw) {
        if (raw == null || raw.isBlank()) return false;
        String clean = raw.replace("-", "").trim().toUpperCase(Locale.ROOT);
        return VALID_MACHINE_ID_PATTERN.matcher(clean).matches();
    }

    public String issueLeadToken(String rawMachine) {
        if (!isValidMachineId(rawMachine)) return "";
        String clean = rawMachine.replace("-", "").trim().toUpperCase(Locale.ROOT);
        if (tokenService != null) {
            try {
                return tokenService.signPurposePayload("LEAD_STATUS", clean);
            } catch (Exception ignored) {}
        }
        long ts = Instant.now().getEpochSecond();
        return ts + "." + LicenseHeartbeatSigner.sign(clean, ts);
    }

    public boolean verifyLeadToken(String rawMachine, String token) {
        if (!isValidMachineId(rawMachine) || token == null || token.isBlank()) return false;
        String clean = rawMachine.replace("-", "").trim().toUpperCase(Locale.ROOT);
        String trimmed = token.trim();
        if (tokenService != null && !trimmed.contains(".")) {
            try {
                return tokenService.verifyPurposeSignature("LEAD_STATUS", clean, trimmed);
            } catch (Exception ignored) {}
        }
        int dot = trimmed.indexOf('.');
        if (dot > 0 && dot < trimmed.length() - 1) {
            return LicenseHeartbeatSigner.verify(clean, trimmed.substring(0, dot), trimmed.substring(dot + 1));
        }
        return false;
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private TransactionTemplate requiresNewTx;

    public ClientRegistryService(JpaNativeRepository jdbc,
                                 @Autowired(required = false) BusinessWhatsappService whatsappService,
                                 @Autowired(required = false) SmtpMailService mailService) {
        this.jdbc = jdbc;
        this.whatsappService = whatsappService;
        this.mailService = mailService;
    }

    @Autowired(required = false)
    void setTransactionManager(PlatformTransactionManager transactionManager) {
        if (transactionManager != null) {
            TransactionTemplate tpl = new TransactionTemplate(transactionManager);
            tpl.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTx = tpl;
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void onApplicationReady() {
        initDefaultClientsIfEmpty();
    }

    private void runOptionalIsolated(Runnable work) {
        try {
            if (requiresNewTx != null && TransactionSynchronizationManager.isActualTransactionActive()) {
                requiresNewTx.executeWithoutResult(status -> work.run());
            } else {
                work.run();
            }
        } catch (Exception ignored) {}
    }

    private void initDefaultClientsIfEmpty() {
        runOptionalIsolated(() -> {
            jdbc.update("""
                CREATE TABLE IF NOT EXISTS client_user_session_log (
                    id BIGSERIAL PRIMARY KEY,
                    machine_id VARCHAR(64) NOT NULL,
                    username VARCHAR(120) NOT NULL,
                    role_code VARCHAR(64) DEFAULT 'USER',
                    work_date DATE NOT NULL DEFAULT CURRENT_DATE,
                    session_start TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    session_end TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    duration_seconds BIGINT NOT NULL DEFAULT 0,
                    is_active BOOLEAN NOT NULL DEFAULT TRUE
                )
            """);
            jdbc.update("CREATE INDEX IF NOT EXISTS idx_client_user_session_lookup ON client_user_session_log(machine_id, username, work_date)");
        });
        runOptionalIsolated(() -> jdbc.update(
                "DELETE FROM licensed_client_registry WHERE UPPER(TRIM(company_name)) = 'JASVI INDUSTRIES' " +
                        "AND id NOT IN (SELECT id FROM licensed_client_registry WHERE UPPER(TRIM(company_name)) = 'JASVI INDUSTRIES' ORDER BY valid_until DESC, id DESC LIMIT 1)"
        ));
        try {
            Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM licensed_client_registry", Integer.class);
            if (count == null || count == 0) {
                String[] seed = {"Platform Administrator", "", ""};
                runOptionalIsolated(() -> {
                    Map<String, Object> u = jdbc.queryForMap(
                            "SELECT full_name, email, phone FROM users WHERE LOWER(username) = 'superadmin' OR UPPER(COALESCE(role, '')) = 'SUPER_ADMIN' ORDER BY id ASC LIMIT 1"
                    );
                    if (u.get("full_name") != null && !String.valueOf(u.get("full_name")).isBlank()) seed[0] = String.valueOf(u.get("full_name")).trim();
                    if (u.get("phone") != null && !String.valueOf(u.get("phone")).isBlank()) seed[1] = String.valueOf(u.get("phone")).trim();
                    if (u.get("email") != null && !String.valueOf(u.get("email")).isBlank()) seed[2] = String.valueOf(u.get("email")).trim();
                });

                registerClient(Map.of(
                        "companyName", "JASVI INDUSTRIES",
                        "machineId", HardwareFingerprintUtil.getDisplayMachineId(),
                        "contactPerson", seed[0],
                        "phone", seed[1],
                        "email", seed[2],
                        "tier", "GOLD",
                        "maxUsers", 5,
                        "annualFee", 3500.00,
                        "notes", "Anchor Headquarter Production Machine",
                        "days", 365
                ));
            }
        } catch (Exception e) {
            log.warn("Could not seed default client in licensed_client_registry: {}", e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getClients(String query, String status) {
        StringBuilder sql = new StringBuilder("SELECT r.id, r.company_name, r.machine_id, r.contact_person, r.phone, r.email, " +
                "r.tier, r.max_users, r.annual_fee, r.issued_at, r.valid_until, r.status, r.license_payload_enc, r.notes, r.row_version, " +
                "r.remote_url, r.last_heartbeat_at, r.client_version, " +
                "COALESCE((SELECT COUNT(DISTINCT LOWER(t.username)) FROM client_user_telemetry t " +
                "WHERE (t.machine_id = r.machine_id OR UPPER(TRIM(COALESCE(t.company_name, ''))) = UPPER(TRIM(COALESCE(r.company_name, '')))) " +
                "AND t.work_date = CAST((CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata') AS date) " +
                "AND COALESCE(t.is_active_now, false) = true " +
                "AND t.last_heartbeat >= CURRENT_TIMESTAMP - INTERVAL '3 minutes'), 0) AS active_users_count, " +
                "COALESCE((SELECT SUM(COALESCE(t.total_seconds_today, 0)) FROM client_user_telemetry t " +
                "WHERE (t.machine_id = r.machine_id OR UPPER(TRIM(COALESCE(t.company_name, ''))) = UPPER(TRIM(COALESCE(r.company_name, '')))) " +
                "AND t.work_date = CAST((CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata') AS date)), 0) AS today_total_seconds, " +
                "COALESCE((SELECT COUNT(DISTINCT LOWER(t.username)) FROM client_user_telemetry t " +
                "WHERE (t.machine_id = r.machine_id OR UPPER(TRIM(COALESCE(t.company_name, ''))) = UPPER(TRIM(COALESCE(r.company_name, '')))) " +
                "AND t.work_date = CAST((CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata') AS date) " +
                "AND (COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL)), 0) AS today_users_count, " +
                "r.features, COALESCE(r.is_purchased, true) AS is_purchased, r.last_alert_sent_at, r.kicked_at, r.kick_reason, " +
                "COALESCE(r.company_code, '') AS company_code, COALESCE(r.pending_registrations_count, 0) AS pending_registrations_count, " +
                "COALESCE(r.pending_registrations_summary, '') AS pending_registrations_summary " +
                "FROM licensed_client_registry r WHERE 1=1 ");
        List<Object> params = new ArrayList<>();

        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            String normalizedStatus = status.trim().toUpperCase(Locale.ROOT);
            if ("EXPIRING".equals(normalizedStatus)) {
                sql.append("AND UPPER(COALESCE(r.status, '')) = 'ACTIVE' AND r.valid_until BETWEEN CURRENT_TIMESTAMP AND (CURRENT_TIMESTAMP + INTERVAL '30 days') ");
            } else if ("EXPIRED".equals(normalizedStatus)) {
                sql.append("AND (UPPER(COALESCE(r.status, '')) = 'EXPIRED' OR (UPPER(COALESCE(r.status, '')) = 'ACTIVE' AND r.valid_until < CURRENT_TIMESTAMP)) ");
            } else {
                sql.append("AND UPPER(COALESCE(r.status, '')) = ? ");
                params.add(normalizedStatus);
            }
        }

        if (query != null && !query.isBlank()) {
            String q = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
            sql.append("AND (LOWER(r.company_name) LIKE ? OR LOWER(COALESCE(r.company_code, '')) LIKE ? OR LOWER(r.machine_id) LIKE ? OR LOWER(r.contact_person) LIKE ? OR LOWER(r.phone) LIKE ?) ");
            params.add(q);
            params.add(q);
            params.add(q);
            params.add(q);
            params.add(q);
        }

        sql.append("ORDER BY r.id DESC");
        return jdbc.queryForList(sql.toString(), params.toArray());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getClientById(Long id) {
        List<Map<String, Object>> list = jdbc.queryForList(
                "SELECT id, company_name, COALESCE(company_code, '') AS company_code, machine_id, contact_person, phone, email, " +
                        "tier, max_users, annual_fee, issued_at, valid_until, status, license_payload_enc, notes, row_version, " +
                        "remote_url, last_heartbeat_at, client_version, active_users_count, features, " +
                        "COALESCE(is_purchased, true) AS is_purchased, last_alert_sent_at, kicked_at, kick_reason, " +
                        "COALESCE(pending_registrations_count, 0) AS pending_registrations_count, " +
                        "COALESCE(pending_registrations_summary, '') AS pending_registrations_summary " +
                        "FROM licensed_client_registry WHERE id = ?", id
        );
        if (list.isEmpty()) {
            throw new NoSuchElementException("Client not found in registry with ID: " + id);
        }
        return list.getFirst();
    }

    @Transactional
    public Map<String, Object> registerClient(Map<String, Object> req) {
        String companyName = String.valueOf(req.getOrDefault("companyName", "New Client")).trim();
        String rawMachine = String.valueOf(req.getOrDefault("machineId", HardwareFingerprintUtil.getDisplayMachineId())).trim();
        String machineId = rawMachine.replace("-", "").toUpperCase(Locale.ROOT);
        String contactPerson = req.get("contactPerson") != null ? String.valueOf(req.get("contactPerson")).trim() : "";
        String phone = req.get("phone") != null ? String.valueOf(req.get("phone")).trim() : "";
        String email = req.get("email") != null ? String.valueOf(req.get("email")).trim() : "";
        String tier = req.get("tier") != null ? String.valueOf(req.get("tier")).trim().toUpperCase(Locale.ROOT) : "GOLD";
        int maxUsers = req.get("maxUsers") instanceof Number n ? n.intValue() : 5;
        BigDecimal annualFee = req.get("annualFee") instanceof Number n ? BigDecimal.valueOf(n.doubleValue()) : new BigDecimal("3500.00");
        String notes = req.get("notes") != null ? String.valueOf(req.get("notes")) : "";
        String remoteUrl = req.get("remoteUrl") != null ? String.valueOf(req.get("remoteUrl")).trim() : null;
        if (remoteUrl != null && remoteUrl.isBlank()) remoteUrl = null;
        int days = req.get("days") instanceof Number n ? n.intValue() : 365;
        if (days <= 0) days = 365;

        Long existingId = null;
        if (req.get("id") != null) {
            try {
                existingId = Long.parseLong(String.valueOf(req.get("id")).trim());
            } catch (Exception ignored) {}
        }

        boolean isPurchased = !(Boolean.FALSE.equals(req.get("isPurchased"))
                || "false".equalsIgnoreCase(String.valueOf(req.get("isPurchased"))));

        Instant now = Instant.now();
        Instant validUntil = null;
        if (req.get("validUntilOverride") != null) {
            validUntil = toInstant(req.get("validUntilOverride"));
        }
        if (validUntil == null && existingId != null && Boolean.TRUE.equals(req.get("preserveValidity"))) {
            try {
                List<Map<String, Object>> ex = jdbc.queryForList("SELECT valid_until FROM licensed_client_registry WHERE id = ?", existingId);
                if (!ex.isEmpty()) validUntil = toInstant(ex.getFirst().get("valid_until"));
            } catch (Exception ignored) {}
        }
        if (validUntil == null) {
            validUntil = now.plus(days, ChronoUnit.DAYS);
        }

        List<String> features = extractFeatures(req, tier);
        String featuresStr = String.join(",", features);
        String companyCode = resolveOrGenerateCompanyCode(req.get("companyCode"), companyName, existingId);

        // Generate signed license payload
        String licenseKey = "JASVI-" + tier + "-" + (System.currentTimeMillis() % 1000000);
        LicensePayload payload = new LicensePayload(
                licenseKey,
                companyName,
                machineId,
                tier,
                now.minus(1, ChronoUnit.DAYS),
                validUntil,
                14,
                maxUsers,
                features
        );

        String signature = signPayload(payload);
        String payloadJson;
        try {
            Map<String, Object> tokenMap = Map.of(
                    "licenseKey", payload.licenseKey(),
                    "companyName", payload.companyName(),
                    "machineHash", payload.machineHash(),
                    "tier", payload.tier(),
                    "validFrom", payload.validFrom().toString(),
                    "validUntil", payload.validUntil().toString(),
                    "gracePeriodDays", payload.gracePeriodDays(),
                    "maxUsers", payload.maxUsers(),
                    "features", payload.features(),
                    "signature", signature
            );
            payloadJson = objectMapper.writeValueAsString(tokenMap);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize license payload JSON", e);
        }

        if (existingId != null) {
            jdbc.update(
                    "UPDATE licensed_client_registry SET " +
                            "company_name = ?, " +
                            "company_code = ?, " +
                            "machine_id = ?, " +
                            "contact_person = ?, " +
                            "phone = ?, " +
                            "email = ?, " +
                            "tier = ?, " +
                            "max_users = ?, " +
                            "annual_fee = ?, " +
                            "valid_until = ?, " +
                            "status = 'ACTIVE', " +
                            "is_purchased = ?, " +
                            "kicked_at = NULL, " +
                            "kick_reason = NULL, " +
                            "last_alert_sent_at = NULL, " +
                            "last_offline_alert_at = NULL, " +
                            "seat_alert_sent_at = NULL, " +
                            "last_expiry_alert_stage = NULL, " +
                            "last_expiry_alert_at = NULL, " +
                            "license_payload_enc = ?, " +
                            "notes = ?, " +
                            "remote_url = COALESCE(?, licensed_client_registry.remote_url), " +
                            "features = ?, " +
                            "row_version = licensed_client_registry.row_version + 1 " +
                            "WHERE id = ?",
                    companyName,
                    companyCode,
                    machineId,
                    contactPerson,
                    phone,
                    email,
                    tier,
                    maxUsers,
                    annualFee,
                    java.util.Date.from(validUntil),
                    isPurchased,
                    payloadJson,
                    notes,
                    remoteUrl,
                    featuresStr,
                    existingId
            );
        } else {
            jdbc.update(
                    "INSERT INTO licensed_client_registry (company_name, company_code, machine_id, contact_person, phone, email, " +
                            "tier, max_users, annual_fee, issued_at, valid_until, status, is_purchased, license_payload_enc, notes, row_version, remote_url, features) " +
                            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, ?, 'ACTIVE', ?, ?, ?, 1, ?, ?) " +
                            "ON CONFLICT (machine_id) DO UPDATE SET " +
                            "company_name = EXCLUDED.company_name, " +
                            "company_code = COALESCE(NULLIF(TRIM(licensed_client_registry.company_code), ''), EXCLUDED.company_code), " +
                            "contact_person = EXCLUDED.contact_person, " +
                            "phone = EXCLUDED.phone, " +
                            "email = EXCLUDED.email, " +
                            "tier = EXCLUDED.tier, " +
                            "max_users = EXCLUDED.max_users, " +
                            "annual_fee = EXCLUDED.annual_fee, " +
                            "valid_until = EXCLUDED.valid_until, " +
                            "status = 'ACTIVE', " +
                            "is_purchased = EXCLUDED.is_purchased, " +
                            "kicked_at = NULL, " +
                            "kick_reason = NULL, " +
                            "last_alert_sent_at = NULL, " +
                            "last_offline_alert_at = NULL, " +
                            "seat_alert_sent_at = NULL, " +
                            "last_expiry_alert_stage = NULL, " +
                            "last_expiry_alert_at = NULL, " +
                            "license_payload_enc = EXCLUDED.license_payload_enc, " +
                            "notes = EXCLUDED.notes, " +
                            "remote_url = COALESCE(EXCLUDED.remote_url, licensed_client_registry.remote_url), " +
                            "features = EXCLUDED.features, " +
                            "row_version = licensed_client_registry.row_version + 1",
                    companyName,
                    companyCode,
                    machineId,
                    contactPerson,
                    phone,
                    email,
                    tier,
                    maxUsers,
                    annualFee,
                    java.util.Date.from(validUntil),
                    isPurchased,
                    payloadJson,
                    notes,
                    remoteUrl,
                    featuresStr
            );
        }

        runOptionalIsolated(() -> jdbc.update(
                "DELETE FROM licensed_client_registry WHERE UPPER(TRIM(company_name)) = 'JASVI INDUSTRIES' " +
                        "AND id NOT IN (SELECT id FROM licensed_client_registry WHERE UPPER(TRIM(company_name)) = 'JASVI INDUSTRIES' ORDER BY valid_until DESC, id DESC LIMIT 1)"
        ));

        final Instant resolvedValidFrom = payload.validFrom();
        final Instant resolvedValidUntil = validUntil;
        final String resolvedLicenseKey = licenseKey;
        final String resolvedContact = contactPerson;
        final String resolvedEmail = email;
        final String resolvedPhone = phone;
        runOptionalIsolated(() -> {
            syncHostAppLicenseIfLocalMachine(
                    machineId, resolvedLicenseKey, companyName, tier, maxUsers,
                    resolvedValidFrom, resolvedValidUntil, featuresStr, companyCode,
                    signature, payload.toCanonicalString()
            );
            String hostClean = HardwareFingerprintUtil.getDisplayMachineId().replace("-", "").toUpperCase(Locale.ROOT);
            if (machineId.equalsIgnoreCase(hostClean) || "JASVI INDUSTRIES".equalsIgnoreCase(companyName)) {
                // Rule 17 (Zero Mock Data): Dynamically cascade Master Organization Contact from Tab 1 to SuperAdmin identity & alerts
                if (resolvedEmail != null && !resolvedEmail.isBlank()) {
                    jdbc.update(
                            "UPDATE users SET email = ?, full_name = COALESCE(NULLIF(?, ''), full_name) " +
                                    "WHERE LOWER(username) = 'superadmin' OR UPPER(COALESCE(role, '')) = 'SUPER_ADMIN'",
                            resolvedEmail.trim(), resolvedContact != null ? resolvedContact.trim() : null
                    );
                    saveSetting("licensing.superadmin_email", resolvedEmail.trim());
                }
                if (resolvedPhone != null && !resolvedPhone.isBlank()) {
                    jdbc.update(
                            "UPDATE users SET phone = ? " +
                                    "WHERE LOWER(username) = 'superadmin' OR UPPER(COALESCE(role, '')) = 'SUPER_ADMIN'",
                            resolvedPhone.trim()
                    );
                    saveSetting("licensing.superadmin_whatsapp", resolvedPhone.trim());
                }
            }
        });

        List<Map<String, Object>> rows;
        if (existingId != null) {
            rows = jdbc.queryForList("SELECT * FROM licensed_client_registry WHERE id = ?", existingId);
        } else {
            rows = jdbc.queryForList("SELECT * FROM licensed_client_registry WHERE machine_id = ?", machineId);
        }
        return rows.isEmpty() ? getClients(null, "ALL").getFirst() : rows.getFirst();
    }

    private void syncHostAppLicenseIfLocalMachine(
            String machineId,
            String licenseKey,
            String companyName,
            String tier,
            int maxUsers,
            Instant validFrom,
            Instant validUntil,
            String featuresStr,
            String companyCode,
            String signature,
            String canonicalPayload
    ) {
        String hostClean = HardwareFingerprintUtil.getDisplayMachineId().replace("-", "").toUpperCase(Locale.ROOT);
        if (machineId == null || !machineId.equalsIgnoreCase(hostClean)) {
            return;
        }
        jdbc.update(
                "UPDATE app_license SET license_key = ?, machine_hash = ?, tier = ?, max_users = ?, valid_from = ?, valid_until = ?, features = ?, " +
                        "company_code = COALESCE(NULLIF(?, ''), company_code), signature = ?, canonical_payload = ?, " +
                        "last_verified_at = CURRENT_TIMESTAMP, status = 'ACTIVE' WHERE UPPER(TRIM(company_name)) = ?",
                licenseKey,
                machineId,
                tier,
                maxUsers,
                java.util.Date.from(validFrom),
                java.util.Date.from(validUntil),
                featuresStr,
                companyCode,
                signature,
                canonicalPayload,
                companyName.toUpperCase(Locale.ROOT)
        );
        LicenseVerifierService verifier = verifierProvider != null ? verifierProvider.getIfAvailable() : null;
        if (verifier != null) {
            verifier.invalidateCache();
        }
    }

    String resolveOrGenerateCompanyCode(Object rawRequested, String companyName, Long existingId) {
        String requested = rawRequested == null ? "" : String.valueOf(rawRequested).trim().toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9-]", "");
        if (!requested.isBlank()) {
            return requested.length() > 32 ? requested.substring(0, 32) : requested;
        }
        if (existingId != null) {
            try {
                List<String> existing = jdbc.query(
                        "SELECT COALESCE(company_code, '') FROM licensed_client_registry WHERE id = ?",
                        (rs, i) -> rs.getString(1), existingId
                );
                if (!existing.isEmpty() && existing.getFirst() != null && !existing.getFirst().isBlank()) {
                    return existing.getFirst().trim();
                }
            } catch (Exception ignored) {}
        }
        String cleanSlug = (companyName == null ? "" : companyName).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        String prefix = cleanSlug.length() >= 4 ? cleanSlug.substring(0, 4) : (cleanSlug.isBlank() ? "CMP" : cleanSlug);
        int seq = 1;
        try {
            Long maxId = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) + 1 FROM licensed_client_registry", Long.class);
            if (maxId != null && maxId > 0) seq = maxId.intValue();
        } catch (Exception ignored) {}
        for (int attempt = 0; attempt < 50; attempt++) {
            String candidate = String.format(Locale.ROOT, "%s-%03d", prefix, seq + attempt);
            try {
                Long dup = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM licensed_client_registry WHERE UPPER(TRIM(COALESCE(company_code, ''))) = ?",
                        Long.class, candidate
                );
                if (dup == null || dup == 0) return candidate;
            } catch (Exception ignored) {
                return candidate;
            }
        }
        return prefix + "-" + (System.currentTimeMillis() % 10000);
    }

    @Transactional
    public Map<String, Object> renewClient(Long id, int additionalDays) {
        return renewClient(id, additionalDays, null, null);
    }

    @Transactional
    public Map<String, Object> renewClient(Long id, int additionalDays, String utrReference, Double amountPaid) {
        Map<String, Object> client = getClientById(id);
        int days = additionalDays <= 0 ? 365 : additionalDays;

        Instant currentExpiry = toInstant(client.get("valid_until"));

        Instant now = Instant.now();
        Instant base = (currentExpiry != null && currentExpiry.isAfter(now)) ? currentExpiry : now;
        Instant newExpiry = base.plus(days, ChronoUnit.DAYS);

        String companyName = String.valueOf(client.get("company_name"));
        String machineId = String.valueOf(client.get("machine_id"));
        String tier = String.valueOf(client.get("tier"));
        int maxUsers = client.get("max_users") instanceof Number n ? n.intValue() : 5;

        String licenseKey = "JASVI-" + tier + "-" + (System.currentTimeMillis() % 1000000);
        List<String> features = extractFeatures(client, tier);
        String featuresStr = String.join(",", features);
        LicensePayload payload = new LicensePayload(
                licenseKey,
                companyName,
                machineId,
                tier,
                now.minus(1, ChronoUnit.DAYS),
                newExpiry,
                14,
                maxUsers,
                features
        );

        String signature = signPayload(payload);
        String payloadJson;
        try {
            Map<String, Object> tokenMap = Map.of(
                    "licenseKey", payload.licenseKey(),
                    "companyName", payload.companyName(),
                    "machineHash", payload.machineHash(),
                    "tier", payload.tier(),
                    "validFrom", payload.validFrom().toString(),
                    "validUntil", payload.validUntil().toString(),
                    "gracePeriodDays", payload.gracePeriodDays(),
                    "maxUsers", payload.maxUsers(),
                    "features", payload.features(),
                    "signature", signature
            );
            payloadJson = objectMapper.writeValueAsString(tokenMap);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize license payload JSON", e);
        }

        jdbc.update(
                "UPDATE licensed_client_registry SET " +
                        "valid_until = ?, " +
                        "issued_at = CURRENT_TIMESTAMP, " +
                        "status = 'ACTIVE', " +
                        "is_purchased = TRUE, " +
                        "kicked_at = NULL, " +
                        "kick_reason = NULL, " +
                        "last_alert_sent_at = NULL, " +
                        "last_offline_alert_at = NULL, " +
                        "seat_alert_sent_at = NULL, " +
                        "license_payload_enc = ?, " +
                        "features = ?, " +
                        "last_expiry_alert_stage = NULL, " +
                        "last_expiry_alert_at = NULL, " +
                        "row_version = row_version + 1 " +
                        "WHERE id = ?",
                java.util.Date.from(newExpiry),
                payloadJson,
                featuresStr,
                id
        );

        runOptionalIsolated(() -> syncHostAppLicenseIfLocalMachine(
                machineId, licenseKey, companyName, tier, maxUsers,
                payload.validFrom(), newExpiry, featuresStr, null,
                signature, payload.toCanonicalString()
        ));

        final int daysForAudit = days;
        runOptionalIsolated(() -> {
            if (auditService != null) {
                auditService.log("LICENSE", id, "APPROVED",
                        "Subscription renewed +" + daysForAudit + " days for " + companyName + " (" + machineId + ")"
                                + (utrReference != null && !utrReference.isBlank() ? " • Ref: " + utrReference.trim() : ""));
            }
        });

        Map<String, Object> updated = getClientById(id);
        final String utrSafe = (utrReference != null && !utrReference.isBlank()) ? utrReference.trim() : "Manual Renewal";
        final double paidVal = amountPaid != null && amountPaid > 0 ? amountPaid
                : (updated.get("annual_fee") instanceof Number fn ? fn.doubleValue() : 0.0);
        final int finalDays = days;
        Thread.ofVirtual().name("license-renewal-dispatch").start(() -> dispatchRenewalReceipt(updated, finalDays, utrSafe, paidVal));
        return updated;
    }

    private void dispatchRenewalReceipt(Map<String, Object> client, int days, String utrRef, double amountPaid) {
        if (client == null) return;
        String email = client.get("email") != null ? String.valueOf(client.get("email")).trim() : "";
        String phone = client.get("phone") != null ? String.valueOf(client.get("phone")).replaceAll("[^0-9]", "") : "";
        if (email.isBlank() && phone.isBlank()) return;
        String company = String.valueOf(client.getOrDefault("company_name", "Valued Client"));
        String tier = String.valueOf(client.getOrDefault("tier", "GOLD"));
        String machineId = String.valueOf(client.getOrDefault("machine_id", ""));
        String validUntil = String.valueOf(client.getOrDefault("valid_until", ""));
        var templates = org.example.server.communication.ServerNotificationTemplateService.forJdbc(jdbc);
        String issuerBrand = getSetting("licensing.issuer_brand", templates.companyName() + " ERP");
        String supportEmail = templates.companySupportEmail();
        String amountText = java.text.NumberFormat.getCurrencyInstance(Locale.of("en", "IN")).format(amountPaid);
        Map<String, String> tokens = Map.of(
                "CompanyName", company,
                "Tier", tier,
                "MachineId", machineId,
                "ValidUntil", validUntil,
                "RenewalDays", Integer.toString(days),
                "AmountPaid", amountText,
                "UtrReference", utrRef,
                "IssuerBrand", issuerBrand,
                "SupportEmail", supportEmail
        );
        if (!email.isBlank()) {
            try {
                String kpiHtml = org.example.shared.communication.TokenTemplateEngine.kpiGridHtml(
                        "Subscription Renewal Receipt",
                        List.of(
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("Amount Paid", amountText, "Verified Receipt", "#15803d"),
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("Extended By", days + " Days", tier + " Tier", "#0369a1"),
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("New Valid Until", validUntil, "Active License", "#0f172a")
                        ),
                        3
                );
                String metaRows = org.example.shared.communication.TokenTemplateEngine.keyValueSectionHtml(
                        "License & Payment Particulars",
                        "#15803d",
                        List.of(
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Company Name", company, false),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Authorized Machine ID", machineId, true),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("UTR / Settlement Ref", utrRef, true, "#15803d", "#dcfce7"),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Subscription Tier", tier, false)
                        )
                );
                var rendered = templates.renderRichEmail(
                        "subscription_renewal_receipt",
                        tokens,
                        new org.example.server.communication.ServerNotificationTemplateService.RichCardStyle(
                                "#15803d", "#166534",
                                "BILLING & LICENSING",
                                "RENEWED",
                                "#15803d",
                                issuerBrand + " Renewal Confirmation",
                                company + " • License extended through " + validUntil,
                                "Subscription renewed for " + company + ": " + amountText + " (" + days + " days, valid until " + validUntil + ").",
                                List.of(
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("COMPANY", company),
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("TIER", tier),
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("VALID UNTIL", validUntil, "#15803d")
                                ),
                                List.of(kpiHtml, metaRows),
                                List.of(),
                                issuerBrand + (supportEmail.isBlank() ? "" : " • Support: " + supportEmail),
                                null
                        )
                );
                Long clientId = client.get("id") instanceof Number n ? n.longValue() : null;
                if (emailOutboxService != null) {
                    emailOutboxService.sendWithOutbox(new org.example.server.communication.EmailOutboxService.OutboxSendRequest(
                            email, null, null, rendered.subject(), rendered.body(),
                            List.of(), null, null, null, "LICENSE", clientId, machineId, "subscription_renewal_receipt"
                    ));
                } else if (mailService != null && mailService.isConfigured()) {
                    mailService.sendBusiness(email, rendered.subject(), rendered.body());
                }
            } catch (Exception ex) {
                log.debug("Renewal confirmation email failed for {}: {}", company, ex.getMessage());
            }
        }
        if (!phone.isBlank() && whatsappService != null) {
            try {
                String target = phone.length() == 10 ? "91" + phone : phone;
                String msg = templates.renderWhatsapp("subscription_renewal_receipt", tokens);
                whatsappService.sendText(new WahaDtos.TextSendRequest(target, msg, null));
            } catch (Exception ex) {
                log.debug("Renewal confirmation WhatsApp failed for {}: {}", company, ex.getMessage());
            }
        }
    }

    private List<String> extractFeatures(Map<String, Object> req, String tier) {
        if (req != null) {
            Object featObj = req.get("features");
            if (featObj instanceof List<?> list) {
                List<String> result = new ArrayList<>();
                for (Object item : list) {
                    if (item != null && !String.valueOf(item).isBlank()) {
                        result.add(String.valueOf(item).trim().toUpperCase(Locale.ROOT));
                    }
                }
                if (!result.isEmpty()) return Collections.unmodifiableList(result);
            } else if (featObj instanceof String str && !str.isBlank()) {
                String[] parts = str.split("[,;\\s]+");
                List<String> result = new ArrayList<>();
                for (String p : parts) {
                    String c = p.replace("\"", "").replace("'", "").trim().toUpperCase(Locale.ROOT);
                    if (!c.isEmpty()) result.add(c);
                }
                if (!result.isEmpty()) return Collections.unmodifiableList(result);
            }
        }
        return resolveFeaturesForTier(tier);
    }

    public List<String> resolveFeaturesForTier(String tier) {
        String t = tier == null ? "GOLD" : tier.trim().toUpperCase(Locale.ROOT);
        try {
            List<String> dbFeatures = jdbc.query(
                    "SELECT features FROM licensing_plan WHERE UPPER(TRIM(tier_code)) = ? AND is_active = 1 LIMIT 1",
                    (rs, rowNum) -> rs.getString("features"),
                    t
            );
            if (!dbFeatures.isEmpty() && dbFeatures.getFirst() != null && !dbFeatures.getFirst().isBlank()) {
                List<String> parsed = LicenseVerifierService.parseFeatures(dbFeatures.getFirst());
                if (!parsed.isEmpty()) return List.copyOf(org.example.shared.PermissionCatalog.expandFeatureTokens(parsed));
            }
        } catch (Exception ignored) {}
        return defaultFeaturesForTier(t);
    }

    public static List<String> defaultFeaturesForTier(String tier) {
        List<String> all = new ArrayList<>();
        for (var m : org.example.shared.PermissionCatalog.subscriptionModules()) {
            all.add(m.key());
        }
        return List.copyOf(org.example.shared.PermissionCatalog.expandFeatureTokens(all));
    }

    static Instant toInstant(Object obj) {
        if (obj == null) return null;
        if (obj instanceof Instant i) return i;
        if (obj instanceof java.util.Date d) return d.toInstant();
        if (obj instanceof ZonedDateTime zdt) return zdt.toInstant();
        if (obj instanceof OffsetDateTime odt) return odt.toInstant();
        if (obj instanceof LocalDateTime ldt) return ldt.atZone(ZoneId.systemDefault()).toInstant();
        if (obj instanceof LocalDate ld) return ld.atStartOfDay(ZoneId.systemDefault()).toInstant();
        if (obj instanceof Number num) return Instant.ofEpochMilli(num.longValue());
        if (obj instanceof String str) {
            String s = str.trim();
            if (s.isEmpty()) return null;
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
        return null;
    }

    @Transactional
    public boolean revokeClient(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT machine_id, company_name FROM licensed_client_registry WHERE id = ?", id);
        int updated = jdbc.update(
                "UPDATE licensed_client_registry SET status = 'REVOKED', is_purchased = FALSE, row_version = row_version + 1 WHERE id = ?",
                id
        );
        if (updated > 0 && !rows.isEmpty()) {
            String rawMachine = String.valueOf(rows.getFirst().getOrDefault("machine_id", ""));
            String machineId = rawMachine.replace("-", "").toUpperCase(Locale.ROOT);
            String companyName = String.valueOf(rows.getFirst().getOrDefault("company_name", ""));
            runOptionalIsolated(() -> jdbc.update(
                    "UPDATE client_user_telemetry SET is_active_now = false, last_logout_today = CURRENT_TIMESTAMP " +
                            "WHERE UPPER(REPLACE(machine_id, '-', '')) = ?", machineId));
            runOptionalIsolated(() -> jdbc.update(
                    "DELETE FROM auth_session WHERE user_id IN (" +
                            "SELECT DISTINCT u.id FROM users u JOIN client_user_telemetry t ON LOWER(u.username) = LOWER(t.username) " +
                            "WHERE UPPER(REPLACE(t.machine_id, '-', '')) = ? AND UPPER(COALESCE(u.role, '')) <> 'SUPER_ADMIN')",
                    machineId));
            runOptionalIsolated(() -> {
                String hostClean = HardwareFingerprintUtil.getDisplayMachineId().replace("-", "").toUpperCase(Locale.ROOT);
                if (machineId.equalsIgnoreCase(hostClean) || "JASVI INDUSTRIES".equalsIgnoreCase(companyName)) {
                    jdbc.update("UPDATE app_license SET status = 'REVOKED' WHERE UPPER(TRIM(company_name)) = ?",
                            companyName.trim().toUpperCase(Locale.ROOT));
                    LicenseVerifierService verifier = verifierProvider != null ? verifierProvider.getIfAvailable() : null;
                    if (verifier != null) verifier.invalidateCache();
                }
            });
        }
        return updated > 0;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getStats() {
        Integer totalClients = jdbc.queryForObject("SELECT COUNT(*) FROM licensed_client_registry", Integer.class);
        Integer active = jdbc.queryForObject(
                "SELECT COUNT(*) FROM licensed_client_registry WHERE status = 'ACTIVE' AND valid_until > CURRENT_TIMESTAMP",
                Integer.class
        );
        Integer expiring = jdbc.queryForObject(
                "SELECT COUNT(*) FROM licensed_client_registry WHERE status = 'ACTIVE' AND valid_until BETWEEN CURRENT_TIMESTAMP AND (CURRENT_TIMESTAMP + INTERVAL '30 days')",
                Integer.class
        );
        BigDecimal arr = jdbc.queryForObject(
                "SELECT COALESCE(SUM(annual_fee), 0) FROM licensed_client_registry WHERE status = 'ACTIVE'",
                BigDecimal.class
        );

        return Map.of(
                "totalClients", totalClients != null ? totalClients : 0,
                "activeClients", active != null ? active : 0,
                "expiringClients", expiring != null ? expiring : 0,
                "arr", arr != null ? arr : BigDecimal.ZERO
        );
    }

    private String signPayload(LicensePayload payload) {
        try {
            String keyBase64 = resolveInstanceSigningKey();
            PrivateKey privateKey = Ed25519CryptoUtil.loadPrivateKey(keyBase64);
            return Ed25519CryptoUtil.signString(payload.toCanonicalString(), privateKey);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Failed to sign license with master private key", e);
        }
    }

    private String resolveInstanceSigningKey() {
        return tryResolveConfiguredPrivateKey(configuredWorkspacePath, configuredPrivateKeyFile)
                .map(ResolvedKey::privateKeyBase64)
                .orElseThrow(() -> new IllegalStateException(MISSING_SIGNING_KEY_MSG));
    }

    private boolean isCloudManagedEnvironment() {
        String env = deploymentEnv != null ? deploymentEnv.trim().toUpperCase(Locale.ROOT) : "LOCAL";
        return "PROD".equals(env) || "PRODUCTION".equals(env) || "UAT".equals(env) || "STAGING".equals(env);
    }

    public SigningKeyDescriptor getSigningKeyStatus() {
        Optional<ResolvedKey> resolved = tryResolveConfiguredPrivateKey(configuredWorkspacePath, configuredPrivateKeyFile);
        java.nio.file.Path localPath = resolveWorkspaceSigningKeyPath(configuredWorkspacePath);
        boolean editable = !isCloudManagedEnvironment() && localPath != null;
        String hint;
        if (isCloudManagedEnvironment()) {
            hint = "Cloud " + deploymentEnv + " server reads JASVI_LICENSE_PRIVATE_KEY from /etc/dse-erp/";
        } else if (localPath != null) {
            hint = localPath.toString();
        } else {
            hint = "Set JASVI_LICENSE_PRIVATE_KEY env or DSE_WORKSPACE_PATH";
        }
        return new SigningKeyDescriptor(
                resolved.isPresent(),
                resolved.map(ResolvedKey::source).orElse("NONE"),
                editable,
                hint
        );
    }

    public SigningKeyDescriptor saveSigningPrivateKey(String rawKeyBase64) {
        if (isCloudManagedEnvironment()) {
            throw new IllegalStateException(
                    "On " + deploymentEnv + " servers, configure JASVI_LICENSE_PRIVATE_KEY in /etc/dse-erp/ rather than saving via UI.");
        }
        String clean = normalizeBase64Key(rawKeyBase64);
        if (clean.isBlank()) {
            throw new IllegalArgumentException("Master Ed25519 private key is required.");
        }
        try {
            PrivateKey privateKey = Ed25519CryptoUtil.loadPrivateKey(clean);
            String probeSig = Ed25519CryptoUtil.signString("jasvi-master-signing-key-probe", privateKey);
            if (!Ed25519CryptoUtil.verifyStringWithEmbeddedKey("jasvi-master-signing-key-probe", probeSig)) {
                throw new IllegalArgumentException(
                        "Private key does not match this build's embedded Master Public Key.");
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid Ed25519 PKCS#8 Base64 private key.", e);
        }

        java.nio.file.Path target = resolveWorkspaceSigningKeyPath(configuredWorkspacePath);
        if (target == null) {
            throw new IllegalStateException("Server workspace Config folder is not configured (set dse.workspace.path or JASVI_LICENSE_PRIVATE_KEY).");
        }
        try {
            java.nio.file.Path parent = target.getParent();
            if (parent != null) {
                java.nio.file.Files.createDirectories(parent);
            }
            java.nio.file.Files.writeString(target, clean + System.lineSeparator(), StandardCharsets.UTF_8);
            restrictOwnerOnlyPermissions(target);
        } catch (Exception e) {
            throw new IllegalStateException("Could not store master signing key file safely: " + e.getMessage(), e);
        }
        runOptionalIsolated(() -> {
            if (auditService != null) {
                auditService.log("SECURITY", 0L, "KEY_CONFIGURED", "Master Ed25519 signing key configured in host workspace Config");
            }
        });
        return getSigningKeyStatus();
    }

    private static void restrictOwnerOnlyPermissions(java.nio.file.Path path) {
        try {
            java.io.File file = path.toFile();
            file.setReadable(false, false);
            file.setReadable(true, true);
            file.setWritable(false, false);
            file.setWritable(true, true);
        } catch (Exception ignored) {}
        try {
            var perms = java.nio.file.attribute.PosixFilePermissions.fromString("rw-------");
            java.nio.file.Files.setPosixFilePermissions(path, perms);
        } catch (Exception ignored) {}
    }

    public String resolveDefaultServerPublicUrl() {
        String env = deploymentEnv != null ? deploymentEnv.trim().toUpperCase(Locale.ROOT) : "LOCAL";
        return switch (env) {
            case "PROD", "PRODUCTION" -> prodPublicUrl != null && !prodPublicUrl.isBlank() ? prodPublicUrl.trim() : "";
            case "UAT", "STAGING" -> uatPublicUrl != null && !uatPublicUrl.isBlank() ? uatPublicUrl.trim() : "";
            default -> {
                String tunnelUrl = getSetting("remote_access.last_tunnel_url", null);
                if (tunnelUrl != null && !tunnelUrl.isBlank()) yield tunnelUrl.trim();
                yield localPublicUrl != null && !localPublicUrl.isBlank() ? localPublicUrl.trim() : "http://localhost:58080";
            }
        };
    }

    public String resolveEffectiveServerPublicUrl() {
        String env = deploymentEnv != null ? deploymentEnv.trim().toUpperCase(Locale.ROOT) : "LOCAL";
        String savedUrl = getSetting("licensing.server_public_url", null);

        // In LOCAL / DEV mode, ignore saved cloud domains (they cannot route to local machine)
        if ("LOCAL".equals(env) || "DEV".equals(env) || "TEST".equals(env)) {
            if (savedUrl != null && !savedUrl.isBlank()
                    && (prodPublicUrl.isBlank() || !savedUrl.contains(prodPublicUrl.replaceFirst("^https?://", "")))
                    && (uatPublicUrl.isBlank() || !savedUrl.contains(uatPublicUrl.replaceFirst("^https?://", "")))) {
                return savedUrl.trim();
            }
            String tunnelUrl = getSetting("remote_access.last_tunnel_url", null);
            if (tunnelUrl != null && !tunnelUrl.isBlank()) return tunnelUrl.trim();
            return localPublicUrl != null && !localPublicUrl.isBlank() ? localPublicUrl.trim() : "http://localhost:58080";
        }

        return (savedUrl != null && !savedUrl.isBlank()) ? savedUrl.trim() : resolveDefaultServerPublicUrl();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getCommercialSettings() {
        Map<String, Object> result = new LinkedHashMap<>();

        // Dynamically resolve Master Organization Contact from Tab 1 (primary client in licensed_client_registry)
        String masterEmail = resolveMasterRegistryField("email");
        String masterPhone = resolveMasterRegistryField("phone");

        // Fallback dynamically to users table where username = 'superadmin'
        if (masterEmail == null || masterEmail.isBlank()) {
            masterEmail = resolveSuperAdminUserField("email");
        }
        if (masterPhone == null || masterPhone.isBlank()) {
            masterPhone = resolveSuperAdminUserField("phone");
        }

        String defaultEmail = (masterEmail != null && !masterEmail.isBlank()) ? masterEmail : getSetting("licensing.superadmin_email", "");
        String defaultPhone = (masterPhone != null && !masterPhone.isBlank()) ? masterPhone : getSetting("licensing.superadmin_whatsapp", "");

        String templatesCompany = org.example.server.communication.ServerNotificationTemplateService.forJdbc(jdbc).companyName();
        String supportBrand = getSetting("licensing.issuer_brand", templatesCompany);
        String supportEmail = getSetting("licensing.support_email", defaultEmail != null ? defaultEmail : getSetting("company.email", ""));
        result.put("supportPhone", getSetting("licensing.support_phone", (defaultPhone != null && !defaultPhone.isBlank()) ? defaultPhone : ""));
        result.put("supportEmail", supportEmail);
        result.put("issuerBrand", supportBrand);
        result.put("upiVpa", getSetting("licensing.upi_vpa", ""));
        result.put("payeeName", getSetting("licensing.payee_name", templatesCompany));
        result.put("gstRate", getSetting("licensing.gst_rate", "18.00"));
        result.put("whatsappTemplateLead", getSetting("licensing.whatsapp_template_lead",
                "Hello " + supportBrand + " Team, I am {CompanyName} ({ContactPerson}, {Phone}). Terminal ID: {MachineId}. Please activate our " + supportBrand + " license."));
        result.put("whatsappTemplateIssued", getSetting("licensing.whatsapp_template_issued",
                getSetting("whatsapp.template.license_activation.body",
                        "Dear {CompanyName}, your {IssuerBrand} {Tier} license is approved! Terminal ID: {MachineId}. Valid Until: {ValidUntil}. Thank you for choosing {IssuerBrand}.")));
        result.put("superAdminEmail", defaultEmail != null ? defaultEmail : "");
        result.put("superAdminWhatsapp", defaultPhone != null ? defaultPhone : "");
        result.put("serverPublicUrl", resolveEffectiveServerPublicUrl());
        SigningKeyDescriptor signingKey = getSigningKeyStatus();
        result.put("signingKeyConfigured", signingKey.configured());
        result.put("signingKeySource", signingKey.source());
        result.put("signingKeyEditable", signingKey.editable());
        result.put("signingKeyStorageHint", signingKey.storageHint());
        return result;
    }

    @Transactional
    public void saveCommercialSettings(Map<String, Object> settings) {
        if (settings == null) return;
        saveSetting("licensing.support_phone", settings.get("supportPhone"));
        saveSetting("licensing.support_email", settings.get("supportEmail"));
        saveSetting("licensing.issuer_brand", settings.get("issuerBrand"));
        saveSetting("licensing.upi_vpa", settings.get("upiVpa"));
        saveSetting("licensing.payee_name", settings.get("payeeName"));
        saveSetting("licensing.gst_rate", settings.get("gstRate"));
        saveSetting("licensing.whatsapp_template_lead", settings.get("whatsappTemplateLead"));
        saveSetting("licensing.whatsapp_template_issued", settings.get("whatsappTemplateIssued"));
        saveSetting("licensing.superadmin_email", settings.get("superAdminEmail"));
        saveSetting("licensing.superadmin_whatsapp", settings.get("superAdminWhatsapp"));
        saveSetting("licensing.server_public_url", settings.get("serverPublicUrl"));
        Object rawSigningKey = settings.get("signingPrivateKey");
        if (rawSigningKey != null && !String.valueOf(rawSigningKey).isBlank()) {
            saveSigningPrivateKey(String.valueOf(rawSigningKey));
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getPlans() {
        return jdbc.queryForList(
                "SELECT id, tier_code, plan_name, max_users, annual_fee, validity_days, features, display_order, is_active " +
                        "FROM licensing_plan ORDER BY display_order ASC, id ASC"
        );
    }

    @Transactional
    public Map<String, Object> savePlan(Map<String, Object> req) {
        if (req == null) throw new IllegalArgumentException("Plan details required");
        String tierCode = String.valueOf(req.getOrDefault("tierCode", "CUSTOM")).trim().toUpperCase(Locale.ROOT);
        String planName = String.valueOf(req.getOrDefault("planName", tierCode)).trim();
        int maxUsers = req.get("maxUsers") instanceof Number n ? n.intValue() : 5;
        BigDecimal fee = req.get("annualFee") instanceof Number n ? BigDecimal.valueOf(n.doubleValue()) : new BigDecimal("3500.00");
        int days = req.get("validityDays") instanceof Number n ? n.intValue() : 365;
        Object featObj = req.get("features");
        String features;
        if (featObj instanceof Collection<?> col) {
            List<String> list = new ArrayList<>();
            for (Object item : col) {
                if (item != null && !String.valueOf(item).isBlank()) {
                    list.add(String.valueOf(item).trim().toUpperCase(Locale.ROOT));
                }
            }
            features = String.join(",", list);
        } else if (featObj != null) {
            features = String.valueOf(featObj).trim().toUpperCase(Locale.ROOT);
        } else {
            features = String.join(",", defaultFeaturesForTier(tierCode));
        }
        int order = req.get("displayOrder") instanceof Number n ? n.intValue() : 1;
        int active = Boolean.FALSE.equals(req.get("isActive")) || Integer.valueOf(0).equals(req.get("isActive")) ? 0 : 1;

        jdbc.update("""
                INSERT INTO licensing_plan (tier_code, plan_name, max_users, annual_fee, validity_days, features, display_order, is_active, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (tier_code) DO UPDATE SET
                    plan_name = EXCLUDED.plan_name,
                    max_users = EXCLUDED.max_users,
                    annual_fee = EXCLUDED.annual_fee,
                    validity_days = EXCLUDED.validity_days,
                    features = EXCLUDED.features,
                    display_order = EXCLUDED.display_order,
                    is_active = EXCLUDED.is_active,
                    updated_at = CURRENT_TIMESTAMP
                """, tierCode, planName, maxUsers, fee, days, features, order, active);

        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM licensing_plan WHERE tier_code = ?", tierCode);
        return rows.isEmpty() ? Map.of() : rows.getFirst();
    }

    @Transactional
    public Map<String, Object> deletePlan(Long id) {
        if (id == null) throw new IllegalArgumentException("Plan ID is required");
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM licensing_plan WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Subscription plan not found");
        }
        Map<String, Object> plan = rows.getFirst();
        String tierCode = String.valueOf(plan.getOrDefault("tier_code", "")).trim().toUpperCase(Locale.ROOT);
        Integer activeClients = jdbc.queryForObject(
                "SELECT COUNT(*) FROM licensed_client_registry WHERE UPPER(tier) = ? AND UPPER(status) = 'ACTIVE'",
                Integer.class,
                tierCode
        );
        if (activeClients != null && activeClients > 0) {
            throw new IllegalStateException("Cannot delete plan '" + tierCode + "' while " + activeClients + " active client(s) are assigned to it.");
        }
        jdbc.update("DELETE FROM licensing_plan WHERE id = ?", id);
        return Map.of("deleted", true, "id", id, "tierCode", tierCode);
    }

    private static final long SAME_TIER_RENEWAL_WINDOW_DAYS = 30L;

    @Transactional
    public Map<String, Object> registerLead(Map<String, Object> req) {
        if (req == null) throw new IllegalArgumentException("Registration lead required");
        String company = String.valueOf(req.getOrDefault("companyName", "New Client")).trim();
        String rawMachine = String.valueOf(req.getOrDefault("machineId", "")).trim();
        if (rawMachine.isBlank()) rawMachine = HardwareFingerprintUtil.getDisplayMachineId();
        if (!isValidMachineId(rawMachine)) {
            throw new IllegalArgumentException("Invalid workstation hardware identifier format.");
        }
        String machineId = rawMachine.replace("-", "").toUpperCase(Locale.ROOT);
        String contact = req.get("contactPerson") != null ? String.valueOf(req.get("contactPerson")).trim() : "";
        String phone = req.get("phone") != null ? String.valueOf(req.get("phone")).trim() : "";
        String email = req.get("email") != null ? String.valueOf(req.get("email")).trim() : "";
        if (contact.isBlank() || phone.isBlank() || email.isBlank()) {
            Map<String, String> fallbackContact = resolveFallbackLeadContact(machineId);
            if (contact.isBlank() || "Self-Service UTR Renewal".equalsIgnoreCase(contact)) {
                String fallbackName = fallbackContact.get("contactPerson");
                if (fallbackName != null && !fallbackName.isBlank()) contact = fallbackName;
            }
            if (phone.isBlank() || "N/A".equalsIgnoreCase(phone)) {
                String fallbackPhone = fallbackContact.get("phone");
                if (fallbackPhone != null && !fallbackPhone.isBlank()) phone = fallbackPhone;
            }
            if (email.isBlank()) {
                String fallbackEmail = fallbackContact.get("email");
                if (fallbackEmail != null && !fallbackEmail.isBlank()) email = fallbackEmail;
            }
        }
        String tier = req.get("requestedTier") != null ? String.valueOf(req.get("requestedTier")).trim().toUpperCase(Locale.ROOT) : "GOLD";
        if (tier.isBlank()) tier = "GOLD";
        String notes = req.get("notes") != null ? String.valueOf(req.get("notes")).trim() : "Pre-login desktop auto-registration";
        String remoteUrl = req.get("remoteUrl") != null ? String.valueOf(req.get("remoteUrl")).trim() : null;
        if (remoteUrl != null && remoteUrl.isBlank()) remoteUrl = null;
        String utrRef = req.get("utrReference") != null ? String.valueOf(req.get("utrReference")).trim() : null;
        if (utrRef != null && utrRef.isBlank()) utrRef = null;
        BigDecimal paymentAmount = req.get("paymentAmount") instanceof Number n ? BigDecimal.valueOf(n.doubleValue()) : null;
        String paymentNotes = req.get("paymentNotes") != null ? String.valueOf(req.get("paymentNotes")).trim() : null;
        int requestedDays = req.get("requestedDays") instanceof Number n && n.intValue() > 0 ? n.intValue() : 365;
        boolean relayed = Boolean.TRUE.equals(req.get("_relayedFromLocal"));

        SubscriptionCheck subCheck = evaluateActiveSubscriptionForLead(machineId, tier);
        String currentTierLabel = subCheck.currentTier();
        String requestType = subCheck.requestType();
        if (subCheck.upgradeNote() != null && !subCheck.upgradeNote().isBlank() && !notes.contains(subCheck.upgradeNote())) {
            notes = notes.isBlank() ? subCheck.upgradeNote() : notes + " | " + subCheck.upgradeNote();
        }

        List<Map<String, Object>> existingPending = jdbc.queryForList(
                "SELECT id, contact_person, phone, email FROM licensing_registration_lead WHERE machine_id = ? AND UPPER(status) = 'PENDING' ORDER BY id DESC LIMIT 1",
                machineId);
        Map<String, Object> savedLead;
        if (!existingPending.isEmpty()) {
            Map<String, Object> existingRow = existingPending.getFirst();
            Long existingId = ((Number) existingRow.get("id")).longValue();
            String existingContact = nonEmptyString(existingRow.get("contact_person"));
            String existingPhone = nonEmptyString(existingRow.get("phone"));
            String existingEmail = nonEmptyString(existingRow.get("email"));
            String safeContact = (!existingContact.isBlank() || contact == null || contact.isBlank() || "Self-Service UTR Renewal".equalsIgnoreCase(contact)) ? null : contact;
            String safePhone = (!existingPhone.isBlank() || phone == null || phone.isBlank() || "N/A".equalsIgnoreCase(phone)) ? null : phone;
            String safeEmail = (!existingEmail.isBlank() || email == null || email.isBlank()) ? null : email;
            jdbc.update("""
                    UPDATE licensing_registration_lead SET
                        company_name = COALESCE(NULLIF(?, ''), company_name),
                        contact_person = COALESCE(?, contact_person),
                        phone = COALESCE(?, phone),
                        email = COALESCE(?, email),
                        requested_tier = ?,
                        notes = CASE
                            WHEN ? IS NOT NULL AND ? <> '' THEN CASE
                                WHEN notes IS NULL OR notes = '' THEN ?
                                WHEN notes LIKE CONCAT('%', ?, '%') THEN notes
                                ELSE CONCAT(notes, ' | ', ?)
                            END
                            ELSE notes
                        END,
                        updated_at = CURRENT_TIMESTAMP,
                        remote_url = COALESCE(?, remote_url),
                        utr_reference = COALESCE(?, utr_reference),
                        payment_amount = COALESCE(?, payment_amount),
                        payment_notes = COALESCE(?, payment_notes),
                        requested_days = COALESCE(?, requested_days)
                    WHERE id = ?
                    """, company, safeContact, safePhone, safeEmail, tier,
                    utrRef, utrRef, notes, utrRef, notes,
                    remoteUrl, utrRef, paymentAmount, paymentNotes, requestedDays, existingId);
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM licensing_registration_lead WHERE id = ?", existingId);
            savedLead = rows.isEmpty() ? Map.of() : rows.getFirst();
        } else {
            jdbc.update("""
                    INSERT INTO licensing_registration_lead (company_name, machine_id, contact_person, phone, email, requested_tier, status, notes, updated_at, remote_url, utr_reference, payment_amount, payment_notes, requested_days)
                    VALUES (?, ?, ?, ?, ?, ?, 'PENDING', ?, CURRENT_TIMESTAMP, ?, ?, ?, ?, ?)
                    """, company, machineId, contact, phone, email, tier, notes, remoteUrl, utrRef, paymentAmount, paymentNotes, requestedDays);

            List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM licensing_registration_lead WHERE machine_id = ? ORDER BY id DESC LIMIT 1", machineId);
            savedLead = rows.isEmpty() ? Map.of() : rows.getFirst();
        }

        final Map<String, Object> alertPayload = new LinkedHashMap<>(req);
        alertPayload.put("leadId", savedLead.get("id"));
        alertPayload.put("companyName", savedLead.getOrDefault("company_name", company));
        alertPayload.put("machineId", machineId);
        alertPayload.put("contactPerson", savedLead.getOrDefault("contact_person", contact));
        alertPayload.put("phone", savedLead.getOrDefault("phone", phone));
        alertPayload.put("email", savedLead.getOrDefault("email", email));
        alertPayload.put("requestedTier", tier);
        alertPayload.put("requestedDays", requestedDays);
        alertPayload.put("utrReference", utrRef != null ? utrRef : String.valueOf(savedLead.getOrDefault("utr_reference", "")));
        if (paymentAmount != null) {
            alertPayload.put("paymentAmount", paymentAmount);
        } else if (savedLead.get("payment_amount") instanceof Number pn) {
            alertPayload.put("paymentAmount", pn);
        }
        final String finalRequestType = requestType;
        final String finalCurrentTier = currentTierLabel;
        final boolean finalRelayed = relayed;
        runAfterTxCommitAsync("purchase-request-notify", () -> {
            boolean handledByCloud = !finalRelayed && !isMasterCloudHost() && relaySelfRegisterToMasterIfLocal(alertPayload);
            if (!handledByCloud) {
                dispatchSuperAdminPurchaseRequestAlert(alertPayload, finalRequestType, finalCurrentTier);
                dispatchClientLeadSubmissionReceipt(alertPayload, finalRequestType);
            }
        });
        return savedLead;
    }

    private Map<String, String> resolveFallbackLeadContact(String machineId) {
        String contactPerson = "";
        String phone = "";
        String email = "";
        try {
            List<Map<String, Object>> clients = jdbc.queryForList(
                    "SELECT contact_person, phone, email FROM licensed_client_registry " +
                            "WHERE UPPER(REPLACE(machine_id, '-', '')) = ? ORDER BY id DESC LIMIT 1",
                    machineId
            );
            if (!clients.isEmpty()) {
                Map<String, Object> c = clients.getFirst();
                contactPerson = nonEmptyString(c.get("contact_person"));
                phone = nonEmptyString(c.get("phone"));
                email = nonEmptyString(c.get("email"));
            }
        } catch (Exception ignored) {}
        try {
            if (contactPerson.isBlank() || phone.isBlank() || email.isBlank()) {
                List<Map<String, Object>> admins = jdbc.queryForList(
                        "SELECT full_name, phone, email FROM users " +
                                "WHERE UPPER(TRIM(COALESCE(role, ''))) IN ('ADMIN', 'SUPER_ADMIN') " +
                                "AND COALESCE(active, 1) <> 0 ORDER BY id ASC LIMIT 1"
                );
                if (!admins.isEmpty()) {
                    Map<String, Object> a = admins.getFirst();
                    if (contactPerson.isBlank()) contactPerson = nonEmptyString(a.get("full_name"));
                    if (phone.isBlank()) phone = nonEmptyString(a.get("phone"));
                    if (email.isBlank()) email = nonEmptyString(a.get("email"));
                }
            }
        } catch (Exception ignored) {}
        if (email.isBlank()) email = getSetting("company.email", "");
        if (phone.isBlank()) phone = getSetting("company.phone", "");
        Map<String, String> out = new LinkedHashMap<>();
        out.put("contactPerson", contactPerson);
        out.put("phone", phone);
        out.put("email", email);
        return out;
    }

    private static String nonEmptyString(Object value) {
        if (value == null) return "";
        String text = String.valueOf(value).trim();
        return "null".equalsIgnoreCase(text) ? "" : text;
    }

    private record SubscriptionCheck(String currentTier, String requestType, String upgradeNote) {}

    private SubscriptionCheck evaluateActiveSubscriptionForLead(String machineId, String requestedTier) {
        if (machineId == null || machineId.isBlank()) {
            return new SubscriptionCheck("UNLICENSED", "New Purchase", null);
        }
        List<Map<String, Object>> clients = jdbc.queryForList(
                "SELECT company_name, tier, status, valid_until, kicked_at " +
                        "FROM licensed_client_registry " +
                        "WHERE UPPER(REPLACE(machine_id, '-', '')) = ? ORDER BY id DESC LIMIT 1",
                machineId);
        if (clients.isEmpty()) {
            return new SubscriptionCheck("UNLICENSED", "New Purchase", null);
        }
        Map<String, Object> client = clients.getFirst();
        String status = String.valueOf(client.getOrDefault("status", "")).trim().toUpperCase(Locale.ROOT);
        if (!"ACTIVE".equals(status) || client.get("kicked_at") != null) {
            return new SubscriptionCheck(
                    String.valueOf(client.getOrDefault("tier", "NONE")).trim().toUpperCase(Locale.ROOT),
                    "Reactivation / Renewal",
                    null);
        }
        String currentTier = String.valueOf(client.getOrDefault("tier", "GOLD")).trim().toUpperCase(Locale.ROOT);
        Instant validUntil = toInstant(client.get("valid_until"));
        long daysRemaining = ChronoUnit.DAYS.between(Instant.now(), validUntil);
        if (daysRemaining <= 0) {
            return new SubscriptionCheck(currentTier, "Expired Renewal", null);
        }
        if (daysRemaining > SAME_TIER_RENEWAL_WINDOW_DAYS) {
            String expiryLabel = validUntil.atZone(ZoneId.of("Asia/Kolkata")).toLocalDate().toString();
            if (currentTier.equalsIgnoreCase(requestedTier)) {
                throw new IllegalStateException(
                        "Terminal " + machineId + " already holds an active " + currentTier
                                + " subscription valid until " + expiryLabel + " (" + daysRemaining + " days remaining). "
                                + "Duplicate " + currentTier + " purchase requests are blocked — choose a higher plan to upgrade or renew within "
                                + SAME_TIER_RENEWAL_WINDOW_DAYS + " days of expiry.");
            }
            int currentRank = tierRank(currentTier);
            int requestedRank = tierRank(requestedTier);
            if (currentRank > 0 && requestedRank > 0 && requestedRank < currentRank) {
                throw new IllegalStateException(
                        "Downgrading from active " + currentTier + " to " + requestedTier
                                + " is not permitted while " + daysRemaining + " days remain (valid until " + expiryLabel + ").");
            }
            return new SubscriptionCheck(currentTier, "Plan Upgrade (" + currentTier + " -> " + requestedTier + ")",
                    "Upgrade from " + currentTier + " to " + requestedTier);
        }
        if (currentTier.equalsIgnoreCase(requestedTier)) {
            return new SubscriptionCheck(currentTier, "Early Renewal (" + daysRemaining + "d left)", null);
        }
        return new SubscriptionCheck(currentTier, "Plan Switch (" + currentTier + " -> " + requestedTier + ")",
                "Upgrade/Switch from " + currentTier + " to " + requestedTier);
    }

    static int tierRank(String tier) {
        if (tier == null) return 0;
        return switch (tier.trim().toUpperCase(Locale.ROOT)) {
            case "SILVER" -> 1;
            case "GOLD" -> 2;
            case "PLATINUM" -> 3;
            case "ENTERPRISE" -> 4;
            default -> 0;
        };
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getLeads() {
        return jdbc.queryForList("SELECT * FROM licensing_registration_lead ORDER BY id DESC");
    }

    @Transactional
    public Map<String, Object> approveLead(Long leadId, String tierOverride, Integer daysOverride) {
        List<Map<String, Object>> leads = jdbc.queryForList("SELECT * FROM licensing_registration_lead WHERE id = ?", leadId);
        if (leads.isEmpty()) throw new NoSuchElementException("Lead not found: " + leadId);
        Map<String, Object> lead = leads.getFirst();
        String leadStatus = String.valueOf(lead.getOrDefault("status", "PENDING")).trim().toUpperCase(Locale.ROOT);
        if (!"PENDING".equals(leadStatus)) {
            throw new IllegalStateException("Registration lead #" + leadId + " has already been processed (" + leadStatus + ")");
        }

        String tier = (tierOverride != null && !tierOverride.isBlank())
                ? tierOverride.trim().toUpperCase(Locale.ROOT)
                : String.valueOf(lead.getOrDefault("requested_tier", "GOLD")).trim().toUpperCase(Locale.ROOT);
        int days = (daysOverride != null && daysOverride > 0)
                ? daysOverride
                : (lead.get("requested_days") instanceof Number rd && rd.intValue() > 0 ? rd.intValue() : 365);

        // Fetch plan properties if available
        List<Map<String, Object>> planRows = jdbc.queryForList("SELECT * FROM licensing_plan WHERE tier_code = ?", tier);
        int maxUsers = 5;
        BigDecimal fee = new BigDecimal("3500.00");
        if (!planRows.isEmpty()) {
            Map<String, Object> p = planRows.getFirst();
            if (p.get("max_users") instanceof Number nu) maxUsers = nu.intValue();
            if (p.get("annual_fee") instanceof Number nf) fee = BigDecimal.valueOf(nf.doubleValue());
            if (daysOverride == null && p.get("validity_days") instanceof Number nd) days = nd.intValue();
        }

        String machineId = String.valueOf(lead.getOrDefault("machine_id", "")).replace("-", "").toUpperCase(Locale.ROOT);
        Instant now = Instant.now();
        Instant validUntil = now.plus(days, ChronoUnit.DAYS);
        List<Map<String, Object>> existingClient = jdbc.queryForList(
                "SELECT id, valid_until FROM licensed_client_registry WHERE machine_id = ? ORDER BY id DESC LIMIT 1", machineId);
        if (!existingClient.isEmpty()) {
            Instant existingValid = toInstant(existingClient.getFirst().get("valid_until"));
            Instant base = (existingValid != null && existingValid.isAfter(now)) ? existingValid : now;
            validUntil = base.plus(days, ChronoUnit.DAYS);
        }

        String utr = nonEmptyString(lead.get("utr_reference"));
        Map<String, Object> regReq = new LinkedHashMap<>();
        regReq.put("companyName", lead.get("company_name"));
        regReq.put("machineId", lead.get("machine_id"));
        regReq.put("contactPerson", lead.get("contact_person"));
        regReq.put("phone", lead.get("phone"));
        regReq.put("email", lead.get("email"));
        regReq.put("tier", tier);
        regReq.put("maxUsers", maxUsers);
        regReq.put("annualFee", fee);
        regReq.put("days", days);
        regReq.put("validUntilOverride", validUntil.toString());
        regReq.put("isPurchased", true);
        regReq.put("remoteUrl", lead.get("remote_url"));
        regReq.put("notes", "Approved from Lead #" + leadId + (utr.isBlank() ? "" : " | UTR: " + utr));

        Map<String, Object> client = registerClient(regReq);
        jdbc.update("UPDATE licensing_registration_lead SET status = 'APPROVED', rejection_reason = NULL, reviewed_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id = ?", leadId);
        Map<String, Object> out = new LinkedHashMap<>(client);
        out.put("leadId", leadId);
        out.put("utrReference", utr);
        return out;
    }

    @Transactional
    public Map<String, Object> rejectLead(Long leadId) {
        return rejectLead(leadId, null, null);
    }

    @Transactional
    public Map<String, Object> rejectLead(Long leadId, String rawReason, String actorName) {
        if (leadId == null) throw new IllegalArgumentException("Lead ID is required");
        List<Map<String, Object>> leads = jdbc.queryForList("SELECT * FROM licensing_registration_lead WHERE id = ?", leadId);
        if (leads.isEmpty()) throw new NoSuchElementException("Lead not found: " + leadId);
        Map<String, Object> lead = leads.getFirst();
        String reason = (rawReason == null || rawReason.isBlank())
                ? "Payment reference or workstation details could not be verified."
                : rawReason.trim();
        String reviewedBy = (actorName == null || actorName.isBlank()) ? "Super Admin" : actorName.trim();
        jdbc.update(
                "UPDATE licensing_registration_lead SET status = 'REJECTED', rejection_reason = ?, reviewed_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                reason, leadId
        );
        Map<String, Object> leadCopy = new LinkedHashMap<>(lead);
        leadCopy.put("leadId", leadId);
        runAfterTxCommitAsync("lead-rejection-notify", () -> {
            Map<String, Object> clientDispatch = dispatchClientLeadRejectionNotice(leadCopy, reason, reviewedBy);
            dispatchSuperAdminLeadActionConfirmation(leadId, false, leadCopy, clientDispatch, reason, reviewedBy);
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("success", true);
        out.put("leadId", leadId);
        out.put("status", "REJECTED");
        out.put("rejectionReason", reason);
        return out;
    }

    @Transactional
    public Map<String, Object> deleteLead(Long leadId) {
        if (leadId == null) throw new IllegalArgumentException("Lead ID is required");
        jdbc.update("DELETE FROM licensing_registration_lead WHERE id = ?", leadId);
        return Map.of("success", true, "leadId", leadId, "deleted", true);
    }

    @Transactional
    public Map<String, Object> recordHeartbeat(String rawMachine, String clientVersion, Integer activeUsers, String remoteUrl) {
        return recordHeartbeat(rawMachine, clientVersion, activeUsers, remoteUrl, null, null, null);
    }

    @Transactional
    public Map<String, Object> recordHeartbeat(String rawMachine, String clientVersion, Integer activeUsers, String remoteUrl,
                                               String companyName, String clientIp, List<Map<String, Object>> users) {
        return recordHeartbeat(rawMachine, clientVersion, activeUsers, remoteUrl, companyName, clientIp, users, null, null);
    }

    @Transactional
    public Map<String, Object> recordHeartbeat(String rawMachine, String clientVersion, Integer activeUsers, String remoteUrl,
                                               String companyName, String clientIp, List<Map<String, Object>> users,
                                               Integer pendingRegistrationsCount, String pendingRegistrationsSummary) {
        if (rawMachine == null || rawMachine.isBlank()) return Map.of("status", "UNKNOWN_MACHINE");
        if (!isValidMachineId(rawMachine)) return Map.of("status", "INVALID_MACHINE");
        String machineId = rawMachine.replace("-", "").toUpperCase(Locale.ROOT);

        // 30-day automated telemetry retention purge
        purgeExpiredTelemetry();

        // 1. Process multi-user session & work hours telemetry
        if (users != null && !users.isEmpty()) {
            for (Map<String, Object> user : users) {
                recordSingleUserTelemetry(machineId, companyName, user);
            }
        }
        syncLocalWorkstationUsersIfHost(machineId, companyName);

        boolean relayed = users != null && users.stream().anyMatch(u -> Boolean.TRUE.equals(u.get("relayedFromLocal")));
        PendingRegistrationSnapshot localPending = relayed ? null : collectPendingRegistrationSnapshot();
        int resolvedPendingCount = pendingRegistrationsCount != null
                ? Math.max(0, pendingRegistrationsCount)
                : (localPending != null ? localPending.count() : 0);
        String resolvedPendingSummary = pendingRegistrationsSummary != null
                ? pendingRegistrationsSummary
                : (localPending != null ? localPending.summary() : "");

        relayHeartbeatToCentralCloudAsync(machineId, clientVersion, activeUsers, remoteUrl, companyName, users,
                resolvedPendingCount, resolvedPendingSummary);

        int resolvedActiveUsers;
        if (users != null && !users.isEmpty()) {
            try {
                Long liveCount = jdbc.queryForObject(
                        "SELECT COUNT(DISTINCT LOWER(username)) FROM client_user_telemetry " +
                                "WHERE machine_id = ? " +
                                "AND work_date = CAST((CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata') AS date) " +
                                "AND COALESCE(is_active_now, false) = true " +
                                "AND last_heartbeat >= CURRENT_TIMESTAMP - INTERVAL '3 minutes'",
                        Long.class,
                        machineId
                );
                int telemetryCount = liveCount != null ? liveCount.intValue() : 0;
                resolvedActiveUsers = (activeUsers != null && activeUsers > telemetryCount) ? activeUsers : telemetryCount;
            } catch (Exception ignored) {
                resolvedActiveUsers = activeUsers != null ? Math.max(0, activeUsers) : 0;
            }
        } else {
            resolvedActiveUsers = activeUsers != null ? Math.max(0, activeUsers) : 1;
        }

        StringBuilder updateSql = new StringBuilder("UPDATE licensed_client_registry SET " +
                "last_heartbeat_at = CURRENT_TIMESTAMP, " +
                "client_version = COALESCE(?, client_version), " +
                "active_users_count = ?, " +
                "pending_registrations_count = ?, " +
                "pending_registrations_summary = ? ");
        List<Object> params = new ArrayList<>();
        params.add(clientVersion != null && !clientVersion.isBlank() ? clientVersion.trim() : null);
        params.add(resolvedActiveUsers);
        params.add(resolvedPendingCount);
        params.add(resolvedPendingSummary);

        if (remoteUrl != null && !remoteUrl.isBlank()) {
            updateSql.append(", remote_url = ? ");
            params.add(remoteUrl.trim());
        }
        updateSql.append("WHERE machine_id = ?");
        params.add(machineId);

        int updated = jdbc.update(updateSql.toString(), params.toArray());
        if (updated == 0) {
            // Check if there is an un-bound host license ('AUTO_BIND_HOST') authorized for dynamic binding
            List<Map<String, Object>> autoBindRows = jdbc.queryForList(
                    "SELECT id, company_name FROM licensed_client_registry WHERE machine_id = 'AUTO_BIND_HOST' LIMIT 1"
            );
            if (!autoBindRows.isEmpty()) {
                Long autoBindId = ((Number) autoBindRows.getFirst().get("id")).longValue();
                StringBuilder autoBindSql = new StringBuilder("UPDATE licensed_client_registry SET " +
                        "machine_id = ?, " +
                        "last_heartbeat_at = CURRENT_TIMESTAMP, " +
                        "client_version = COALESCE(?, client_version), " +
                        "active_users_count = ? ");
                List<Object> autoParams = new ArrayList<>();
                autoParams.add(machineId);
                autoParams.add(clientVersion != null && !clientVersion.isBlank() ? clientVersion.trim() : null);
                autoParams.add(resolvedActiveUsers);
                if (remoteUrl != null && !remoteUrl.isBlank()) {
                    autoBindSql.append(", remote_url = ? ");
                    autoParams.add(remoteUrl.trim());
                }
                autoBindSql.append("WHERE id = ?");
                autoParams.add(autoBindId);
                updated = jdbc.update(autoBindSql.toString(), autoParams.toArray());
            }
        }

        if (updated == 0 && companyName != null && !companyName.isBlank()) {
            // Exact company-wide authorized workstation seat recognition (no fuzzy wildcard LIKE)
            List<Map<String, Object>> companyLicenses = jdbc.queryForList(
                    "SELECT id, company_name, tier, max_users, status FROM licensed_client_registry " +
                            "WHERE UPPER(TRIM(company_name)) = UPPER(TRIM(?)) " +
                            "AND status = 'ACTIVE' LIMIT 1",
                    companyName.trim()
            );
            if (!companyLicenses.isEmpty()) {
                Long companyId = ((Number) companyLicenses.getFirst().get("id")).longValue();
                jdbc.update("UPDATE licensed_client_registry SET last_heartbeat_at = CURRENT_TIMESTAMP, " +
                        "client_version = COALESCE(?, client_version), active_users_count = ?, " +
                        "pending_registrations_count = ?, pending_registrations_summary = ? WHERE id = ?",
                        clientVersion != null && !clientVersion.isBlank() ? clientVersion.trim() : null,
                        resolvedActiveUsers, resolvedPendingCount, resolvedPendingSummary, companyId);
                updated = 1;
            }
        }

        if (updated == 0) {
            // Unregistered / Rogue instance detected! Trigger Super Admin security alert
            sendRogueClientSecurityAlerts(machineId, companyName, clientVersion, clientIp, users);
            return Map.of("status", "UNREGISTERED", "machineId", machineId, "isPurchased", false);
        }

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, company_name, tier, status, valid_until, remote_url, last_heartbeat_at, client_version, features, " +
                        "COALESCE(is_purchased, true) AS is_purchased, kicked_at, kick_reason " +
                        "FROM licensed_client_registry WHERE machine_id = ? " +
                        "OR UPPER(REPLACE(machine_id, '-', '')) = UPPER(REPLACE(?, '-', '')) " +
                        "ORDER BY (CASE WHEN UPPER(REPLACE(machine_id, '-', '')) = UPPER(REPLACE(?, '-', '')) THEN 0 ELSE 1 END), id ASC LIMIT 1",
                machineId, machineId, machineId
        );
        if (rows.isEmpty() && companyName != null && !companyName.isBlank()) {
            rows = jdbc.queryForList(
                    "SELECT id, company_name, tier, status, valid_until, remote_url, last_heartbeat_at, client_version, features, " +
                            "COALESCE(is_purchased, true) AS is_purchased, kicked_at, kick_reason " +
                            "FROM licensed_client_registry WHERE status = 'ACTIVE' AND UPPER(TRIM(company_name)) = UPPER(TRIM(?)) " +
                            "ORDER BY id ASC LIMIT 1",
                    companyName.trim()
            );
        }
        if (rows.isEmpty()) {
            return Map.of("status", "UNREGISTERED", "machineId", machineId, "isPurchased", false);
        }
        Map<String, Object> client = rows.getFirst();
        String currentStatus = String.valueOf(client.get("status"));

        // If client is marked BLOCKED or KICKED, immediately alert the client
        if ("BLOCKED".equalsIgnoreCase(currentStatus) || "KICKED".equalsIgnoreCase(currentStatus) || "REVOKED".equalsIgnoreCase(currentStatus)) {
            return Map.of(
                    "status", "BLOCKED",
                    "machineId", machineId,
                    "companyName", client.get("company_name"),
                    "kickReason", client.getOrDefault("kick_reason", "Access revoked by administrator"),
                    "isPurchased", false
            );
        }

        boolean isPurchased = Boolean.TRUE.equals(client.get("is_purchased"));
        // If not purchased or plan is NONE/TRIAL expired, trigger alert
        if (!isPurchased || "NONE".equalsIgnoreCase(String.valueOf(client.get("tier")))) {
            sendRogueClientSecurityAlerts(machineId, companyName, clientVersion, clientIp, users);
        }

        return Map.of(
                "status", currentStatus,
                "companyName", client.get("company_name"),
                "tier", client.get("tier"),
                "validUntil", String.valueOf(client.get("valid_until")),
                "remoteUrl", client.get("remote_url") != null ? client.get("remote_url") : "",
                "clientVersion", client.get("client_version") != null ? client.get("client_version") : "",
                "features", client.get("features") != null ? String.valueOf(client.get("features")) : "",
                "isPurchased", isPurchased
        );
    }

    private void recordSingleUserTelemetry(String machineId, String companyName, Map<String, Object> user) {
        if (user == null || user.isEmpty()) return;
        String username = String.valueOf(user.getOrDefault("username", "")).trim();
        if (username.isBlank()) return;
        String roleCode = String.valueOf(user.getOrDefault("roleCode", "USER")).trim();
        long durationInc = user.get("durationSeconds") instanceof Number n ? n.longValue() : 30L;
        boolean isLogout = Boolean.TRUE.equals(user.get("isLogout"));
        boolean isNewLogin = Boolean.TRUE.equals(user.get("isNewLogin"));
        boolean isActive = !isLogout && Boolean.TRUE.equals(user.getOrDefault("isActive", true));

        String workDateStr = String.valueOf(user.getOrDefault("workDate", "")).trim();
        java.time.LocalDate workDate;
        try {
            workDate = (!workDateStr.isBlank())
                    ? java.time.LocalDate.parse(workDateStr)
                    : java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        } catch (Exception ignored) {
            workDate = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        }

        String depMode = String.valueOf(user.getOrDefault("deploymentMode", user.getOrDefault("deployment_mode", "LOCAL"))).trim();
        if (depMode.isBlank()) depMode = "LOCAL";

        try {
            jdbc.update("""
                INSERT INTO client_user_telemetry (
                    machine_id, company_name, username, role_code, work_date,
                    first_login_today, last_logout_today, last_heartbeat,
                    total_seconds_today, is_active_now, deployment_mode, updated_at
                ) VALUES (
                    ?, ?, ?, ?, CAST(? AS date),
                    CURRENT_TIMESTAMP, CASE WHEN ? = true THEN CURRENT_TIMESTAMP ELSE NULL END, CURRENT_TIMESTAMP,
                    ?, ?, ?, CURRENT_TIMESTAMP
                ) ON CONFLICT (machine_id, username, work_date) DO UPDATE SET
                    first_login_today = COALESCE(client_user_telemetry.first_login_today, CURRENT_TIMESTAMP),
                    last_heartbeat = CURRENT_TIMESTAMP,
                    total_seconds_today = client_user_telemetry.total_seconds_today + EXCLUDED.total_seconds_today,
                    is_active_now = EXCLUDED.is_active_now,
                    deployment_mode = EXCLUDED.deployment_mode,
                    last_logout_today = CASE WHEN EXCLUDED.is_active_now = false THEN CURRENT_TIMESTAMP ELSE client_user_telemetry.last_logout_today END,
                    updated_at = CURRENT_TIMESTAMP
            """, machineId, companyName != null ? companyName : "Client Workspace", username, roleCode,
                    workDate.toString(),
                    isLogout,
                    durationInc, isActive, depMode);

            recordUserSessionSegment(machineId, companyName != null ? companyName : "Client Workspace", username, roleCode, workDate.toString(), durationInc, isActive, isLogout, isNewLogin, depMode);
        } catch (Exception ex) {
            log.warn("Could not record client user telemetry for {}: {}", username, ex.getMessage());
        }
    }

    private boolean hasSessionLogTable() {
        try {
            Boolean exists = jdbc.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = CURRENT_SCHEMA() AND table_name = 'client_user_session_log')",
                    Boolean.class
            );
            return Boolean.TRUE.equals(exists);
        } catch (Exception ignored) {
            return false;
        }
    }

    private void recordUserSessionSegment(String machineId, String companyName, String username, String roleCode,
                                          String workDateStr, long durationInc, boolean isActive, boolean isLogout, boolean isNewLogin, String depMode) {
        if (!hasSessionLogTable()) {
            return;
        }
        try {
            jdbc.update("""
                UPDATE client_user_session_log
                SET is_active = FALSE
                WHERE machine_id = ? AND LOWER(username) = LOWER(?) AND work_date = CAST(? AS date)
                  AND is_active = TRUE
                  AND (? = TRUE OR session_end < CURRENT_TIMESTAMP - INTERVAL '5 minutes')
            """, machineId, username, workDateStr, isNewLogin);

            if (isNewLogin) {
                jdbc.update("""
                    INSERT INTO client_user_session_log (
                        machine_id, company_name, username, role_code, work_date,
                        session_start, session_end, duration_seconds, is_active, deployment_mode
                    ) VALUES (?, ?, ?, ?, CAST(? AS date), CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?, ?, ?)
                """, machineId, companyName != null ? companyName : "Client Workspace", username, roleCode, workDateStr, Math.max(0L, durationInc), isActive && !isLogout, depMode);
                return;
            }

            List<Map<String, Object>> openRows = jdbc.queryForList("""
                SELECT id FROM client_user_session_log
                WHERE machine_id = ? AND LOWER(username) = LOWER(?) AND work_date = CAST(? AS date)
                  AND is_active = TRUE
                  AND session_end >= CURRENT_TIMESTAMP - INTERVAL '5 minutes'
                ORDER BY session_end DESC LIMIT 1
            """, machineId, username, workDateStr);

            if (!openRows.isEmpty() && openRows.getFirst().get("id") instanceof Number idNum) {
                jdbc.update("""
                    UPDATE client_user_session_log
                    SET session_end = CURRENT_TIMESTAMP,
                        duration_seconds = GREATEST(
                            COALESCE(duration_seconds, 0) + ?,
                            CAST(EXTRACT(EPOCH FROM (CURRENT_TIMESTAMP - session_start)) AS BIGINT)
                        ),
                        is_active = ?
                    WHERE id = ?
                """, Math.max(0L, durationInc), isActive && !isLogout, idNum.longValue());
            } else {
                jdbc.update("""
                    INSERT INTO client_user_session_log (
                        machine_id, company_name, username, role_code, work_date,
                        session_start, session_end, duration_seconds, is_active, deployment_mode
                    ) VALUES (?, ?, ?, ?, CAST(? AS date), CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?, ?, ?)
                """, machineId, companyName != null ? companyName : "Client Workspace", username, roleCode, workDateStr, Math.max(0L, durationInc), isActive && !isLogout, depMode);
            }
        } catch (Exception ex) {
            log.warn("Could not record user session segment for {}: {}", username, ex.getMessage());
        }
    }

    private void syncLocalWorkstationUsersIfHost(String machineId, String companyName) {
        try {
            String hostId = HardwareFingerprintUtil.getDisplayMachineId().replace("-", "").toUpperCase(Locale.ROOT);
            if (!hostId.equalsIgnoreCase(machineId)) {
                return;
            }
            String workDate = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString();
            String resolvedCompany = (companyName != null && !companyName.isBlank()) ? companyName : "Jasvi Client Workspace";
            jdbc.update("""
                INSERT INTO client_user_telemetry (
                    machine_id, company_name, username, role_code, work_date,
                    first_login_today, last_logout_today, last_heartbeat,
                    total_seconds_today, is_active_now, updated_at
                )
                SELECT ?, ?, u.username, COALESCE(u.role, 'USER'), CAST(? AS date),
                       NULL, NULL, CURRENT_TIMESTAMP - INTERVAL '10 minutes',
                       0, false, CURRENT_TIMESTAMP
                FROM users u
                WHERE COALESCE(u.active, 1) = 1
                ON CONFLICT (machine_id, username, work_date) DO NOTHING
            """, machineId, resolvedCompany, workDate);
        } catch (Exception ignored) {
        }
    }

    private record PendingRegistrationSnapshot(int count, String summary) {}

    PendingRegistrationSnapshot collectPendingRegistrationSnapshot() {
        try {
            List<Map<String, Object>> pending = jdbc.queryForList("""
                    SELECT username, COALESCE(requested_role, '') AS role,
                           COALESCE(NULLIF(TRIM(company_name), ''), '') AS company_name,
                           COALESCE(notified_admins, '') AS notified_admins
                    FROM registration_request
                    WHERE status = 'PENDING_ADMIN_APPROVAL'
                    ORDER BY requested_at ASC
                    LIMIT 10
                    """);
            if (pending.isEmpty()) {
                return new PendingRegistrationSnapshot(0, "");
            }
            Long totalObj = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM registration_request WHERE status = 'PENDING_ADMIN_APPROVAL'", Long.class);
            int total = totalObj != null ? totalObj.intValue() : pending.size();
            List<String> items = new ArrayList<>();
            for (Map<String, Object> r : pending) {
                String u = String.valueOf(r.getOrDefault("username", ""));
                String role = String.valueOf(r.getOrDefault("role", ""));
                String comp = String.valueOf(r.getOrDefault("company_name", ""));
                String admins = String.valueOf(r.getOrDefault("notified_admins", ""));
                StringBuilder line = new StringBuilder(u);
                if (!role.isBlank()) line.append(" [").append(role).append("]");
                if (!comp.isBlank()) line.append(" → ").append(comp);
                if (!admins.isBlank()) line.append(" (Admin: ").append(admins).append(")");
                items.add(line.toString());
            }
            return new PendingRegistrationSnapshot(total, String.join(" | ", items));
        } catch (Exception ignored) {
            return new PendingRegistrationSnapshot(0, "");
        }
    }

    private void relayHeartbeatToCentralCloudAsync(String machineId, String clientVersion, Integer activeUsers,
                                                   String remoteUrl, String companyName, List<Map<String, Object>> users,
                                                   int pendingRegistrationsCount, String pendingRegistrationsSummary) {
        if (users != null && users.stream().anyMatch(u -> Boolean.TRUE.equals(u.get("relayedFromLocal")))) {
            return;
        }
        String masterUrl = System.getProperty("jasvi.licensing.master-url",
                System.getenv().getOrDefault("JASVI_LICENSING_MASTER_URL", "https://erp.jasviindustries.in")).trim();
        if (masterUrl.isBlank()) return;
        while (masterUrl.endsWith("/")) {
            masterUrl = masterUrl.substring(0, masterUrl.length() - 1);
        }
        String hostId = HardwareFingerprintUtil.getDisplayMachineId().replace("-", "").toUpperCase(Locale.ROOT);
        if (!hostId.equalsIgnoreCase(machineId)) {
            return;
        }
        final String targetMasterUrl = masterUrl;
        Thread.ofVirtual().name("central-licensor-heartbeat-relay").start(() -> {
            try {
                List<Map<String, Object>> enrichedUsers = new ArrayList<>();
                if (users != null) {
                    for (Map<String, Object> u : users) {
                        Map<String, Object> copy = new LinkedHashMap<>(u);
                        copy.put("relayedFromLocal", true);
                        enrichedUsers.add(copy);
                    }
                }
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("machineId", machineId);
                if (clientVersion != null) payload.put("clientVersion", clientVersion);
                if (activeUsers != null) payload.put("activeUsers", activeUsers);
                if (remoteUrl != null) payload.put("remoteUrl", remoteUrl);
                if (companyName != null) payload.put("companyName", companyName);
                payload.put("pendingRegistrationsCount", pendingRegistrationsCount);
                if (pendingRegistrationsSummary != null && !pendingRegistrationsSummary.isBlank()) {
                    payload.put("pendingRegistrationsSummary", pendingRegistrationsSummary);
                }
                payload.put("users", enrichedUsers);

                long ts = Instant.now().getEpochSecond();
                String sig = LicenseHeartbeatSigner.sign(machineId, ts);
                java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(3))
                        .build();
                java.net.http.HttpRequest req = java.net.http.HttpRequest.newBuilder(
                                java.net.URI.create(targetMasterUrl + "/api/license/heartbeat"))
                        .timeout(Duration.ofSeconds(4))
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json")
                        .header(LicenseHeartbeatSigner.HEADER_TIMESTAMP, Long.toString(ts))
                        .header(LicenseHeartbeatSigner.HEADER_SIGNATURE, sig)
                        .POST(java.net.http.HttpRequest.BodyPublishers.ofString(
                                objectMapper.writeValueAsString(payload), StandardCharsets.UTF_8))
                        .build();
                http.send(req, java.net.http.HttpResponse.BodyHandlers.discarding());
            } catch (Exception ignored) {
            }
        });
    }

    private void purgeExpiredTelemetry() {
        try {
            jdbc.update("""
                    INSERT INTO client_telemetry_monthly_summary(
                        machine_id, company_name, year_month, total_work_seconds, active_days,
                        distinct_users, peak_concurrent_users, session_count, archived_at
                    )
                    SELECT machine_id,
                           MAX(company_name),
                           TO_CHAR(work_date, 'YYYY-MM'),
                           COALESCE(SUM(total_seconds_today), 0),
                           COUNT(DISTINCT work_date),
                           COUNT(DISTINCT LOWER(username)),
                           GREATEST(1, COUNT(DISTINCT LOWER(username))),
                           COUNT(*),
                           CURRENT_TIMESTAMP
                    FROM client_user_telemetry
                    WHERE work_date < CURRENT_DATE - INTERVAL '30 days'
                    GROUP BY machine_id, TO_CHAR(work_date, 'YYYY-MM')
                    ON CONFLICT (machine_id, year_month) DO UPDATE SET
                        company_name = COALESCE(EXCLUDED.company_name, client_telemetry_monthly_summary.company_name),
                        total_work_seconds = GREATEST(client_telemetry_monthly_summary.total_work_seconds, EXCLUDED.total_work_seconds),
                        active_days = GREATEST(client_telemetry_monthly_summary.active_days, EXCLUDED.active_days),
                        distinct_users = GREATEST(client_telemetry_monthly_summary.distinct_users, EXCLUDED.distinct_users),
                        peak_concurrent_users = GREATEST(client_telemetry_monthly_summary.peak_concurrent_users, EXCLUDED.peak_concurrent_users),
                        session_count = GREATEST(client_telemetry_monthly_summary.session_count, EXCLUDED.session_count),
                        archived_at = CURRENT_TIMESTAMP
                    """);
            jdbc.update("DELETE FROM client_user_telemetry WHERE work_date < CURRENT_DATE - INTERVAL '30 days'");
        } catch (Exception e) {
            log.warn("Could not archive/purge expired telemetry: {}", e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getClientMonthlyTelemetrySummary(String rawMachine) {
        if (rawMachine == null || rawMachine.isBlank()) return List.of();
        String machineId = rawMachine.replace("-", "").toUpperCase(Locale.ROOT);
        try {
            return jdbc.queryForList("""
                    SELECT machine_id, company_name, year_month, total_work_seconds,
                           active_days, distinct_users, peak_concurrent_users, session_count, archived_at
                    FROM client_telemetry_monthly_summary
                    WHERE machine_id = ? OR UPPER(REPLACE(machine_id, '-', '')) = ?
                    ORDER BY year_month DESC
                    """, machineId, machineId);
        } catch (Exception e) {
            log.debug("Monthly telemetry archive unavailable: {}", e.getMessage());
            return List.of();
        }
    }

    @Transactional(readOnly = true)
    public String fetchActivePayloadForMachine(String rawMachine) {
        if (rawMachine == null || rawMachine.isBlank()) return null;
        String clean = rawMachine.replace("-", "").toUpperCase(Locale.ROOT);
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT license_payload_enc, status
                    FROM licensed_client_registry
                    WHERE (machine_id = ? OR UPPER(REPLACE(machine_id, '-', '')) = ?)
                      AND UPPER(COALESCE(status, '')) = 'ACTIVE'
                    ORDER BY valid_until DESC, id DESC LIMIT 1
                    """, clean, clean);
            if (rows.isEmpty()) return null;
            Object enc = rows.getFirst().get("license_payload_enc");
            return enc == null ? null : String.valueOf(enc);
        } catch (Exception ignored) {
            return null;
        }
    }

    @Transactional
    public List<Map<String, Object>> getClientUserTelemetry(String rawMachine) {
        return getClientUserTelemetry(rawMachine, null, null, null, "DAILY");
    }

    @Transactional
    public List<Map<String, Object>> getClientUserTelemetry(String rawMachine, String targetDateStr) {
        return getClientUserTelemetry(rawMachine, targetDateStr, null, null, "DAILY");
    }

    @Transactional
    public List<Map<String, Object>> getClientUserTelemetry(String rawMachine, String targetDateStr, String fromStr, String toStr) {
        return getClientUserTelemetry(rawMachine, targetDateStr, fromStr, toStr, "DAILY");
    }

    @Transactional
    public List<Map<String, Object>> getClientUserTelemetry(String rawMachine, String targetDateStr, String fromStr, String toStr, String viewMode) {
        if (rawMachine == null || rawMachine.isBlank()) return List.of();
        String machineId = rawMachine.replace("-", "").toUpperCase(Locale.ROOT);
        syncLocalWorkstationUsersIfHost(machineId, null);

        String resolvedCompany = null;
        try {
            List<String> compNames = jdbc.query(
                    "SELECT company_name FROM licensed_client_registry WHERE machine_id = ? OR machine_id = ? LIMIT 1",
                    (rs, idx) -> rs.getString(1),
                    machineId, rawMachine
            );
            if (!compNames.isEmpty() && compNames.getFirst() != null && !compNames.getFirst().isBlank()) {
                resolvedCompany = compNames.getFirst().trim();
            }
        } catch (Exception ignored) {}

        java.time.LocalDate businessToday = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        String todayIst = businessToday.toString();
        String from = fromStr != null && !fromStr.isBlank()
                ? fromStr.trim()
                : (targetDateStr != null && !targetDateStr.isBlank() && !"TODAY".equalsIgnoreCase(targetDateStr) ? targetDateStr.trim() : todayIst);
        String to = toStr != null && !toStr.isBlank() ? toStr.trim() : from;
        if (from.compareTo(to) > 0) {
            String tmp = from;
            from = to;
            to = tmp;
        }

        boolean summaryMode = "SUMMARY".equalsIgnoreCase(viewMode != null ? viewMode.trim() : "");
        boolean hasSessionLog = hasSessionLogTable();

        if (summaryMode) {
            if (hasSessionLog) {
                return jdbc.queryForList("""
                    SELECT t.username,
                           t.role_code,
                           MIN(t.first_login_today) AS first_login_today,
                           MAX(COALESCE(t.last_logout_today, t.last_heartbeat)) AS last_logout_today,
                           MAX(t.last_heartbeat) AS last_heartbeat,
                           SUM(COALESCE(t.total_seconds_today, 0)) AS total_seconds_today,
                           BOOL_OR(t.work_date = CAST(? AS date) AND COALESCE(t.is_active_now, false) AND t.last_heartbeat >= CURRENT_TIMESTAMP - INTERVAL '3 minutes') AS is_active_now,
                           COUNT(DISTINCT CASE WHEN COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL THEN t.work_date END) AS days_active,
                           COALESCE(MAX(sl.total_sessions), COUNT(DISTINCT CASE WHEN COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL THEN t.work_date END)) AS session_count,
                           COALESCE(u.locked, 0) AS is_locked,
                           COALESCE(u.active, 1) AS is_user_active,
                           MAX(COALESCE(t.deployment_mode, 'LOCAL')) AS deployment_mode
                    FROM client_user_telemetry t
                    LEFT JOIN users u ON LOWER(u.username) = LOWER(t.username)
                    LEFT JOIN (
                        SELECT machine_id, LOWER(username) AS uname, COUNT(*) AS total_sessions
                        FROM client_user_session_log
                        WHERE (machine_id = ? OR (CAST(? AS varchar) IS NOT NULL AND UPPER(TRIM(COALESCE(company_name, ''))) = UPPER(TRIM(CAST(? AS varchar)))))
                          AND work_date BETWEEN CAST(? AS date) AND CAST(? AS date)
                        GROUP BY machine_id, LOWER(username)
                    ) sl ON sl.machine_id = t.machine_id AND sl.uname = LOWER(t.username)
                    WHERE (t.machine_id = ? OR (CAST(? AS varchar) IS NOT NULL AND UPPER(TRIM(COALESCE(t.company_name, ''))) = UPPER(TRIM(CAST(? AS varchar)))))
                      AND t.work_date BETWEEN CAST(? AS date) AND CAST(? AS date)
                      AND (COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL OR t.work_date = CAST(? AS date))
                    GROUP BY t.username, t.role_code, u.locked, u.active
                    ORDER BY is_active_now DESC, total_seconds_today DESC, last_heartbeat DESC, t.username ASC
                """, todayIst, machineId, resolvedCompany, resolvedCompany, from, to, machineId, resolvedCompany, resolvedCompany, from, to, todayIst);
            }
            return jdbc.queryForList("""
                SELECT t.username,
                       t.role_code,
                       MIN(t.first_login_today) AS first_login_today,
                       MAX(COALESCE(t.last_logout_today, t.last_heartbeat)) AS last_logout_today,
                       MAX(t.last_heartbeat) AS last_heartbeat,
                       SUM(COALESCE(t.total_seconds_today, 0)) AS total_seconds_today,
                       BOOL_OR(t.work_date = CAST(? AS date) AND COALESCE(t.is_active_now, false) AND t.last_heartbeat >= CURRENT_TIMESTAMP - INTERVAL '3 minutes') AS is_active_now,
                       COUNT(DISTINCT CASE WHEN COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL THEN t.work_date END) AS days_active,
                       COUNT(DISTINCT CASE WHEN COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL THEN t.work_date END) AS session_count,
                       COALESCE(u.locked, 0) AS is_locked,
                       COALESCE(u.active, 1) AS is_user_active,
                       MAX(COALESCE(t.deployment_mode, 'LOCAL')) AS deployment_mode
                FROM client_user_telemetry t
                LEFT JOIN users u ON LOWER(u.username) = LOWER(t.username)
                WHERE (t.machine_id = ? OR (CAST(? AS varchar) IS NOT NULL AND UPPER(TRIM(COALESCE(t.company_name, ''))) = UPPER(TRIM(CAST(? AS varchar)))))
                  AND t.work_date BETWEEN CAST(? AS date) AND CAST(? AS date)
                  AND (COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL OR t.work_date = CAST(? AS date))
                GROUP BY t.username, t.role_code, u.locked, u.active
                ORDER BY is_active_now DESC, total_seconds_today DESC, last_heartbeat DESC, t.username ASC
            """, todayIst, machineId, resolvedCompany, resolvedCompany, from, to, todayIst);
        }

        if (hasSessionLog) {
            return jdbc.queryForList("""
                SELECT t.id, t.machine_id, t.company_name, t.username, t.role_code, t.work_date,
                       t.first_login_today,
                       COALESCE(t.last_logout_today, t.last_heartbeat) AS last_logout_today,
                       t.last_heartbeat,
                       COALESCE(t.total_seconds_today, 0) AS total_seconds_today,
                       (t.work_date = CAST(? AS date) AND COALESCE(t.is_active_now, false) AND t.last_heartbeat >= CURRENT_TIMESTAMP - INTERVAL '3 minutes') AS is_active_now,
                       CASE WHEN COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL THEN 1 ELSE 0 END AS days_active,
                       GREATEST(COALESCE(sl.session_count, 0), CASE WHEN COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL THEN 1 ELSE 0 END) AS session_count,
                       COALESCE(u.locked, 0) AS is_locked,
                       COALESCE(u.active, 1) AS is_user_active,
                       COALESCE(t.deployment_mode, 'LOCAL') AS deployment_mode
                FROM client_user_telemetry t
                LEFT JOIN users u ON LOWER(u.username) = LOWER(t.username)
                LEFT JOIN (
                    SELECT machine_id, LOWER(username) AS uname, work_date, COUNT(*) AS session_count
                    FROM client_user_session_log
                    WHERE (machine_id = ? OR (CAST(? AS varchar) IS NOT NULL AND UPPER(TRIM(COALESCE(company_name, ''))) = UPPER(TRIM(CAST(? AS varchar)))))
                      AND work_date BETWEEN CAST(? AS date) AND CAST(? AS date)
                    GROUP BY machine_id, LOWER(username), work_date
                ) sl ON sl.machine_id = t.machine_id AND sl.uname = LOWER(t.username) AND sl.work_date = t.work_date
                WHERE (t.machine_id = ? OR (CAST(? AS varchar) IS NOT NULL AND UPPER(TRIM(COALESCE(t.company_name, ''))) = UPPER(TRIM(CAST(? AS varchar)))))
                  AND t.work_date BETWEEN CAST(? AS date) AND CAST(? AS date)
                  AND (COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL OR t.work_date = CAST(? AS date))
                ORDER BY t.work_date DESC, is_active_now DESC, COALESCE(t.total_seconds_today, 0) DESC, t.last_heartbeat DESC, t.username ASC
            """, todayIst, machineId, resolvedCompany, resolvedCompany, from, to, machineId, resolvedCompany, resolvedCompany, from, to, todayIst);
        }

        return jdbc.queryForList("""
            SELECT t.id, t.machine_id, t.company_name, t.username, t.role_code, t.work_date,
                   t.first_login_today,
                   COALESCE(t.last_logout_today, t.last_heartbeat) AS last_logout_today,
                   t.last_heartbeat,
                   COALESCE(t.total_seconds_today, 0) AS total_seconds_today,
                   (t.work_date = CAST(? AS date) AND COALESCE(t.is_active_now, false) AND t.last_heartbeat >= CURRENT_TIMESTAMP - INTERVAL '3 minutes') AS is_active_now,
                   CASE WHEN COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL THEN 1 ELSE 0 END AS days_active,
                   CASE WHEN COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL THEN 1 ELSE 0 END AS session_count,
                   COALESCE(u.locked, 0) AS is_locked,
                   COALESCE(u.active, 1) AS is_user_active,
                   COALESCE(t.deployment_mode, 'LOCAL') AS deployment_mode
            FROM client_user_telemetry t
            LEFT JOIN users u ON LOWER(u.username) = LOWER(t.username)
            WHERE (t.machine_id = ? OR (CAST(? AS varchar) IS NOT NULL AND UPPER(TRIM(COALESCE(t.company_name, ''))) = UPPER(TRIM(CAST(? AS varchar)))))
              AND t.work_date BETWEEN CAST(? AS date) AND CAST(? AS date)
              AND (COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL OR t.work_date = CAST(? AS date))
            ORDER BY t.work_date DESC, is_active_now DESC, COALESCE(t.total_seconds_today, 0) DESC, t.last_heartbeat DESC, t.username ASC
        """, todayIst, machineId, resolvedCompany, resolvedCompany, from, to, todayIst);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getClientUserDailyBreakdown(String rawMachine, String username, String fromStr, String toStr) {
        if (rawMachine == null || rawMachine.isBlank() || username == null || username.isBlank()) {
            return List.of();
        }
        String machineId = rawMachine.replace("-", "").toUpperCase(Locale.ROOT);
        String cleanUsername = username.trim();

        String resolvedCompany = null;
        try {
            List<String> compNames = jdbc.query(
                    "SELECT company_name FROM licensed_client_registry WHERE machine_id = ? OR machine_id = ? LIMIT 1",
                    (rs, idx) -> rs.getString(1),
                    machineId, rawMachine
            );
            if (!compNames.isEmpty() && compNames.getFirst() != null && !compNames.getFirst().isBlank()) {
                resolvedCompany = compNames.getFirst().trim();
            }
        } catch (Exception ignored) {}

        java.time.LocalDate businessToday = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        String todayIst = businessToday.toString();
        String from = (fromStr != null && !fromStr.isBlank()) ? fromStr.trim() : businessToday.minusDays(30).toString();
        String to = (toStr != null && !toStr.isBlank()) ? toStr.trim() : todayIst;
        if (from.compareTo(to) > 0) {
            String tmp = from;
            from = to;
            to = tmp;
        }

        List<Map<String, Object>> dailyRows = jdbc.queryForList("""
            SELECT t.work_date,
                   t.username,
                   t.role_code,
                   t.first_login_today,
                   t.last_logout_today,
                   t.last_heartbeat,
                   COALESCE(t.last_logout_today, t.last_heartbeat) AS effective_end_time,
                   COALESCE(t.total_seconds_today, 0) AS total_seconds_today,
                   (t.work_date = CAST(? AS date) AND COALESCE(t.is_active_now, false) AND t.last_heartbeat >= CURRENT_TIMESTAMP - INTERVAL '3 minutes') AS is_active_now
            FROM client_user_telemetry t
            WHERE (t.machine_id = ? OR (CAST(? AS varchar) IS NOT NULL AND UPPER(TRIM(COALESCE(t.company_name, ''))) = UPPER(TRIM(CAST(? AS varchar)))))
              AND LOWER(t.username) = LOWER(?)
              AND t.work_date BETWEEN CAST(? AS date) AND CAST(? AS date)
              AND (COALESCE(t.total_seconds_today, 0) > 0 OR t.first_login_today IS NOT NULL)
            ORDER BY t.work_date DESC
        """, todayIst, machineId, resolvedCompany, resolvedCompany, cleanUsername, from, to);

        Map<String, List<Map<String, Object>>> segmentsByDate = new LinkedHashMap<>();
        if (hasSessionLogTable()) {
            List<Map<String, Object>> allSegments = jdbc.queryForList("""
                SELECT work_date,
                       session_start,
                       session_end,
                       COALESCE(duration_seconds, 0) AS duration_seconds,
                       (work_date = CAST(? AS date) AND COALESCE(is_active, false) AND session_end >= CURRENT_TIMESTAMP - INTERVAL '3 minutes') AS is_active
                FROM client_user_session_log
                WHERE (machine_id = ? OR (CAST(? AS varchar) IS NOT NULL AND UPPER(TRIM(COALESCE(company_name, ''))) = UPPER(TRIM(CAST(? AS varchar)))))
                  AND LOWER(username) = LOWER(?)
                  AND work_date BETWEEN CAST(? AS date) AND CAST(? AS date)
                ORDER BY work_date DESC, session_start ASC
            """, todayIst, machineId, resolvedCompany, resolvedCompany, cleanUsername, from, to);

            for (Map<String, Object> seg : allSegments) {
                String dateKey = String.valueOf(seg.get("work_date"));
                segmentsByDate.computeIfAbsent(dateKey, k -> new ArrayList<>()).add(seg);
            }
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> dayRow : dailyRows) {
            String workDate = String.valueOf(dayRow.get("work_date"));
            List<Map<String, Object>> segments = segmentsByDate.getOrDefault(workDate, List.of());
            if (!segments.isEmpty()) {
                int sessionNum = 1;
                for (Map<String, Object> seg : segments) {
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("session_number", sessionNum++);
                    entry.put("work_date", dayRow.get("work_date"));
                    entry.put("username", dayRow.get("username"));
                    entry.put("role_code", dayRow.get("role_code"));
                    entry.put("session_start", seg.get("session_start"));
                    entry.put("session_end", seg.get("session_end"));
                    entry.put("first_login_today", seg.get("session_start"));
                    entry.put("effective_end_time", seg.get("session_end"));
                    entry.put("duration_seconds", seg.get("duration_seconds"));
                    entry.put("total_seconds_today", seg.get("duration_seconds"));
                    entry.put("day_total_seconds", dayRow.get("total_seconds_today"));
                    boolean activeSeg = Boolean.TRUE.equals(seg.get("is_active")) && Boolean.TRUE.equals(dayRow.get("is_active_now"));
                    entry.put("is_active_now", activeSeg);
                    result.add(entry);
                }
            } else {
                Map<String, Object> fallback = new LinkedHashMap<>(dayRow);
                fallback.put("session_number", 1);
                fallback.put("session_start", dayRow.get("first_login_today"));
                fallback.put("session_end", dayRow.get("effective_end_time"));
                fallback.put("duration_seconds", dayRow.get("total_seconds_today"));
                fallback.put("day_total_seconds", dayRow.get("total_seconds_today"));
                result.add(fallback);
            }
        }
        return result;
    }

    @Transactional
    public Map<String, Object> releaseWorkstation(String rawMachine) {
        if (rawMachine == null || rawMachine.isBlank()) {
            return Map.of("success", false, "message", "Invalid machine ID");
        }
        String machineId = rawMachine.replace("-", "").toUpperCase(Locale.ROOT);
        int updated = jdbc.update(
                "UPDATE licensed_client_registry SET status = 'RELEASED', is_purchased = FALSE, " +
                        "notes = CONCAT(COALESCE(notes, ''), ' [Workstation released by SuperAdmin on ', CURRENT_TIMESTAMP, ']') " +
                        "WHERE machine_id = ? OR UPPER(REPLACE(machine_id, '-', '')) = ?",
                machineId, machineId
        );
        runOptionalIsolated(() -> jdbc.update(
                "UPDATE client_user_telemetry SET is_active_now = false, last_logout_today = CURRENT_TIMESTAMP WHERE UPPER(REPLACE(machine_id, '-', '')) = ?", machineId));
        runOptionalIsolated(() -> jdbc.update(
                "DELETE FROM auth_session WHERE user_id IN (" +
                        "SELECT DISTINCT u.id FROM users u JOIN client_user_telemetry t ON LOWER(u.username) = LOWER(t.username) " +
                        "WHERE UPPER(REPLACE(t.machine_id, '-', '')) = ? AND UPPER(COALESCE(u.role, '')) <> 'SUPER_ADMIN')",
                machineId));
        runOptionalIsolated(() -> {
            String hostClean = HardwareFingerprintUtil.getDisplayMachineId().replace("-", "").toUpperCase(Locale.ROOT);
            if (machineId.equalsIgnoreCase(hostClean)) {
                jdbc.update("UPDATE app_license SET status = 'RELEASED' WHERE UPPER(REPLACE(machine_hash, '-', '')) = ?", machineId);
                LicenseVerifierService verifier = verifierProvider != null ? verifierProvider.getIfAvailable() : null;
                if (verifier != null) verifier.invalidateCache();
            }
        });
        return Map.of("success", updated > 0, "machineId", machineId, "status", "RELEASED");
    }

    @Transactional
    public Map<String, Object> kickClientUserSession(String rawMachine, String username) {
        if (rawMachine == null || rawMachine.isBlank() || username == null || username.isBlank()) {
            return Map.of("success", false, "message", "Invalid machine or username");
        }
        String machineId = rawMachine.replace("-", "").toUpperCase(Locale.ROOT);
        String targetUser = username.trim();
        if ("ALL".equalsIgnoreCase(targetUser)) {
            jdbc.update(
                    "UPDATE client_user_telemetry SET is_active_now = false, last_logout_today = CURRENT_TIMESTAMP " +
                            "WHERE UPPER(REPLACE(machine_id, '-', '')) = ? " +
                            "AND work_date = CAST((CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata') AS date)",
                    machineId
            );
            runOptionalIsolated(() -> jdbc.update(
                    "DELETE FROM auth_session WHERE user_id IN (" +
                            "SELECT DISTINCT u.id FROM users u JOIN client_user_telemetry t ON LOWER(u.username) = LOWER(t.username) " +
                            "WHERE UPPER(REPLACE(t.machine_id, '-', '')) = ? AND UPPER(COALESCE(u.role, '')) <> 'SUPER_ADMIN')",
                    machineId));
            return Map.of("success", true, "machineId", machineId, "username", "ALL", "status", "KICKED");
        }
        jdbc.update(
                "UPDATE client_user_telemetry SET is_active_now = false, last_logout_today = CURRENT_TIMESTAMP " +
                        "WHERE UPPER(REPLACE(machine_id, '-', '')) = ? AND LOWER(username) = LOWER(?) " +
                        "AND work_date = CAST((CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata') AS date)",
                machineId, targetUser
        );
        runOptionalIsolated(() -> jdbc.update(
                "DELETE FROM auth_session WHERE user_id IN (SELECT id FROM users WHERE LOWER(username) = LOWER(?))",
                targetUser));
        return Map.of("success", true, "machineId", machineId, "username", targetUser, "status", "KICKED");
    }

    @Transactional
    public Map<String, Object> lockClientUser(String rawMachine, String username) {
        if (username == null || username.isBlank()) {
            return Map.of("success", false, "message", "Invalid username");
        }
        String targetUser = username.trim();
        jdbc.update("UPDATE users SET locked = 1, lock_reason = 'LICENSOR_ADMIN', row_version = row_version + 1 WHERE LOWER(username) = LOWER(?)", targetUser);
        runOptionalIsolated(() -> jdbc.update(
                "DELETE FROM auth_session WHERE user_id IN (SELECT id FROM users WHERE LOWER(username) = LOWER(?))",
                targetUser));
        if (rawMachine != null && !rawMachine.isBlank()) {
            String machineId = rawMachine.replace("-", "").toUpperCase(Locale.ROOT);
            jdbc.update(
                    "UPDATE client_user_telemetry SET is_active_now = false, last_logout_today = CURRENT_TIMESTAMP " +
                            "WHERE UPPER(REPLACE(machine_id, '-', '')) = ? AND LOWER(username) = LOWER(?) " +
                            "AND work_date = CAST((CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata') AS date)",
                    machineId, targetUser
            );
        }
        return Map.of("success", true, "username", targetUser, "status", "LOCKED");
    }

    @Transactional
    public Map<String, Object> unlockClientUser(String rawMachine, String username) {
        if (username == null || username.isBlank()) {
            return Map.of("success", false, "message", "Invalid username");
        }
        String targetUser = username.trim();
        jdbc.update("UPDATE users SET locked = 0, lock_reason = 'NONE', failed_attempts = 0, mfa_failed_attempts = 0, row_version = row_version + 1 WHERE LOWER(username) = LOWER(?)", targetUser);
        return Map.of("success", true, "username", targetUser, "status", "UNLOCKED");
    }

    @Transactional
    public Map<String, Object> setUserActiveStatus(String rawMachine, String username, boolean active) {
        if (username == null || username.isBlank()) {
            return Map.of("success", false, "message", "Invalid username");
        }
        String targetUser = username.trim();
        jdbc.update("UPDATE users SET active = ?, row_version = row_version + 1 WHERE LOWER(username) = LOWER(?)", active ? 1 : 0, targetUser);
        if (!active) {
            runOptionalIsolated(() -> jdbc.update(
                    "DELETE FROM auth_session WHERE user_id IN (SELECT id FROM users WHERE LOWER(username) = LOWER(?))",
                    targetUser));
            if (rawMachine != null && !rawMachine.isBlank()) {
                String machineId = rawMachine.replace("-", "").toUpperCase(Locale.ROOT);
                jdbc.update(
                        "UPDATE client_user_telemetry SET is_active_now = false, last_logout_today = CURRENT_TIMESTAMP " +
                                "WHERE UPPER(REPLACE(machine_id, '-', '')) = ? AND LOWER(username) = LOWER(?) " +
                                "AND work_date = CAST((CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata') AS date)",
                        machineId, targetUser
                );
            }
        }
        return Map.of("success", true, "username", targetUser, "status", active ? "ACTIVE" : "INACTIVE");
    }

    @Transactional
    public void sendRogueClientSecurityAlerts(String machineId, String companyName, String clientVersion, String clientIp, List<Map<String, Object>> users) {
        if (machineId == null || machineId.isBlank()) return;

        // Skip sending rogue security alerts when operating in LOCAL / development mode, unless explicitly triggered for test
        String env = deploymentEnv != null ? deploymentEnv.trim().toUpperCase(Locale.ROOT) : "LOCAL";
        boolean isExplicitTest = machineId != null && machineId.startsWith("TEST-ROGUE-");
        if (!isExplicitTest && ("LOCAL".equals(env) || "DEV".equals(env) || "TEST".equals(env))) {
            log.debug("Suppressing rogue client alert in {} environment for machine {}", env, machineId);
            return;
        }

        // In-memory 24-hour debounce check: prevents spamming even if machine is not yet recorded in DB
        Instant lastMemoryAlert = rogueAlertDebounceMap.get(machineId);
        if (lastMemoryAlert != null && Duration.between(lastMemoryAlert, Instant.now()).toHours() < 24) {
            log.debug("Rogue client alert throttled by in-memory 24h cooldown for machine {}", machineId);
            return;
        }

        // Database debounce check: only send 1 alert per machine per 24 hours
        try {
            List<Map<String, Object>> existing = jdbc.queryForList(
                    "SELECT last_alert_sent_at FROM licensed_client_registry WHERE machine_id = ?", machineId
            );
            if (!existing.isEmpty() && existing.getFirst().get("last_alert_sent_at") != null) {
                Instant lastAlert = toInstant(existing.getFirst().get("last_alert_sent_at"));
                if (lastAlert != null && lastAlert.isAfter(Instant.now().minus(24, ChronoUnit.HOURS))) {
                    rogueAlertDebounceMap.put(machineId, lastAlert);
                    return; // debounced within 24h
                }
            }
        } catch (Exception ignored) {}

        rogueAlertDebounceMap.put(machineId, Instant.now());

        String token = java.util.UUID.randomUUID().toString().replace("-", "") + Long.toHexString(System.currentTimeMillis());
        String tokenHash = sha256Hex(token);

        try {
            jdbc.update(
                    "INSERT INTO license_revocation_token (token, machine_id, company_name, client_ip, expires_at) " +
                            "VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP + INTERVAL '72 hours')",
                    tokenHash, machineId, (companyName != null && !companyName.isBlank()) ? companyName : "Unregistered Client",
                    clientIp != null ? clientIp : "Unknown IP"
            );
            jdbc.update("UPDATE licensed_client_registry SET last_alert_sent_at = CURRENT_TIMESTAMP WHERE machine_id = ?", machineId);
        } catch (Exception ex) {
            log.warn("Could not record revocation token: {}", ex.getMessage());
        }

        String baseUrl = resolveEffectiveServerPublicUrl();
        if (baseUrl.endsWith("/")) baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        String kickUrl = baseUrl + "/api/license/super/kick-client?token=" + token + "&machineId=" + machineId;

        String safeCompany = (companyName != null && !companyName.isBlank()) ? companyName : "Unlicensed Local Instance";
        String safeIp = (clientIp != null && !clientIp.isBlank()) ? clientIp : "Unknown Remote IP";
        String safeVer = (clientVersion != null && !clientVersion.isBlank()) ? clientVersion : org.example.shared.RuntimeContract.appVersion();

        StringBuilder userNames = new StringBuilder();
        if (users != null && !users.isEmpty()) {
            for (Map<String, Object> u : users) {
                if (!userNames.isEmpty()) userNames.append(", ");
                userNames.append(u.getOrDefault("username", "user"));
            }
        } else {
            userNames.append("admin (offline local admin)");
        }

        final String finalUsers = userNames.toString();
        // Virtual thread async execution (Rule 10: Outbound HTTP / SMTP decoupled from DB transactions)
        Thread.ofVirtual().name("rogue-client-alert-dispatcher").start(() -> {
            dispatchSuperAdminWhatsAppAlert(machineId, safeCompany, safeIp, safeVer, finalUsers, kickUrl);
            dispatchSuperAdminEmailAlert(machineId, safeCompany, safeIp, safeVer, finalUsers, kickUrl);
        });
    }

    private void dispatchSuperAdminWhatsAppAlert(String machineId, String company, String ip, String version, String users, String kickUrl) {
        if (whatsappService == null) return;
        // Dynamically resolve Master Phone from Tab 1 (primary client in licensed_client_registry)
        String superAdminPhone = null;
        try {
            String hostClean = HardwareFingerprintUtil.getDisplayMachineId().replace("-", "").toUpperCase(Locale.ROOT);
            superAdminPhone = jdbc.queryForObject(
                    "SELECT phone FROM licensed_client_registry " +
                            "WHERE (UPPER(TRIM(company_name)) = 'JASVI INDUSTRIES' OR UPPER(REPLACE(machine_id, '-', '')) = ?) " +
                            "AND phone IS NOT NULL AND BTRIM(phone) <> '' ORDER BY id ASC LIMIT 1",
                    String.class, hostClean
            );
        } catch (Exception ignored) {}

        if (superAdminPhone == null || superAdminPhone.isBlank()) {
            superAdminPhone = getSetting("licensing.superadmin_whatsapp", "");
        }
        if (superAdminPhone == null || superAdminPhone.isBlank()) {
            try {
                superAdminPhone = jdbc.queryForObject(
                        "SELECT phone FROM users WHERE (LOWER(username) = 'superadmin' OR UPPER(COALESCE(role,'')) = 'SUPER_ADMIN') " +
                                "AND phone IS NOT NULL AND BTRIM(phone) <> '' ORDER BY id ASC LIMIT 1",
                        String.class
                );
            } catch (Exception ignored) {}
        }
        if (superAdminPhone == null || superAdminPhone.isBlank()) {
            superAdminPhone = getSetting("licensing.support_phone", "");
        }
        if (superAdminPhone == null || superAdminPhone.isBlank()) return;

        var templates = org.example.server.communication.ServerNotificationTemplateService.forJdbc(jdbc);
        String supportBrand = getSetting("licensing.issuer_brand", templates.companyName());
        String text = templates.renderWhatsapp(
                "rogue_alert",
                Map.of(
                        "CompanyName", company,
                        "MachineId", machineId,
                        "ClientIp", ip,
                        "Users", users,
                        "ClientVersion", version,
                        "KickUrl", kickUrl,
                        "SupportBrand", supportBrand
                )
        );

        try {
            whatsappService.sendText(new org.example.server.whatsapp.WahaDtos.TextSendRequest(superAdminPhone, text, null));
            log.info("Rogue instance security alert dispatched to Super Admin WhatsApp ({}) for machine {}", superAdminPhone, machineId);
        } catch (Exception e) {
            log.warn("Failed to dispatch rogue instance WhatsApp alert: {}", e.getMessage());
        }
    }

    private void dispatchSuperAdminEmailAlert(String machineId, String company, String ip, String version, String users, String kickUrl) {
        if (mailService == null || !mailService.isConfigured()) return;
        String superAdminEmail = resolveSuperAdminEmail();
        if (superAdminEmail == null || superAdminEmail.isBlank()) return;

        var templates = org.example.server.communication.ServerNotificationTemplateService.forJdbc(jdbc);
        String supportBrand = getSetting("licensing.issuer_brand", templates.companyName());
        var forensicSection = org.example.shared.communication.TokenTemplateEngine.keyValueSectionHtml(
                "Unauthorized Workstation Forensics",
                "#dc2626",
                List.of(
                        new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Reported Company", company, false),
                        new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Machine Fingerprint", machineId, true, "#b91c1c", "#fee2e2"),
                        new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Source IP Address", ip, true),
                        new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Client Build", version, false),
                        new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Observed Local Users", users, false)
                )
        );
        var rendered = templates.renderRichEmail(
                "rogue_alert",
                Map.of(
                        "CompanyName", company,
                        "MachineId", machineId,
                        "ClientIp", ip,
                        "Users", users,
                        "ClientVersion", version,
                        "KickUrl", kickUrl,
                        "SupportBrand", supportBrand
                ),
                new org.example.server.communication.ServerNotificationTemplateService.RichCardStyle(
                        "#dc2626", "#991b1b",
                        "CRITICAL SECURITY ALERT • UNLICENSED INSTANCE",
                        "ROGUE INSTANCE",
                        "#dc2626",
                        "🚨 Unlicensed Workstation Detected",
                        company + " (" + machineId + ")",
                        "CRITICAL: Unlicensed instance detected for " + company + " from IP " + ip,
                        List.of(
                                new org.example.shared.communication.TokenTemplateEngine.MetaColumn("COMPANY", company),
                                new org.example.shared.communication.TokenTemplateEngine.MetaColumn("MACHINE ID", machineId),
                                new org.example.shared.communication.TokenTemplateEngine.MetaColumn("IP ADDRESS", ip, "#dc2626")
                        ),
                        List.of(forensicSection),
                        List.of(new org.example.shared.communication.TokenTemplateEngine.ActionButton(
                                "🛑 INSTANT KICK & BLOCK THIS INSTANCE", kickUrl, "#dc2626")),
                        supportBrand + " Platform Security",
                        null
                )
        );

        try {
            mailService.sendBusiness(superAdminEmail, rendered.subject(), rendered.body());
            log.info("Rogue instance security alert emailed to Super Admin ({}) for machine {}", superAdminEmail, machineId);
        } catch (Exception e) {
            log.warn("Failed to dispatch rogue instance email alert: {}", e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public String previewOneClickKick(String token, String rawMachine) {
        if (token == null || token.isBlank()) {
            return renderKickHtmlResponse(false, "Invalid Token", "Revocation token is missing.", null);
        }
        String tokenTrimmed = token.trim();
        String tokenHash = sha256Hex(tokenTrimmed);
        List<Map<String, Object>> tokenRows = jdbc.queryForList(
                "SELECT * FROM license_revocation_token WHERE token = ? OR token = ?", tokenHash, tokenTrimmed
        );
        if (tokenRows.isEmpty()) {
            return renderKickHtmlResponse(false, "Invalid Token", "This revocation token does not exist or has expired.", null);
        }
        Map<String, Object> tok = tokenRows.getFirst();
        if (tok.get("used_at") != null) {
            return renderKickHtmlResponse(false, "Already Executed", "This instance was already kicked on " + tok.get("used_at"), null);
        }
        Instant expiresAt = toInstant(tok.get("expires_at"));
        if (expiresAt != null && expiresAt.isBefore(Instant.now())) {
            return renderKickHtmlResponse(false, "Token Expired", "This revocation token has expired.", null);
        }
        String targetMachine = String.valueOf(tok.getOrDefault("machine_id", rawMachine == null ? "" : rawMachine));
        String company = String.valueOf(tok.getOrDefault("company_name", "Unlicensed Client"));
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  <title>Confirm Workstation Revocation</title>
                </head>
                <body style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; background-color: #0b1120; color: #f8fafc; margin: 0; padding: 32px 16px; display: flex; justify-content: center; align-items: center; min-height: 80vh;">
                  <div style="max-width: 540px; width: 100%%; background: #1e293b; border-radius: 16px; border: 1px solid #334155; padding: 36px 28px; box-shadow: 0 20px 25px -5px rgba(0, 0, 0, 0.5); text-align: center;">
                    <h2 style="color: #f59e0b; margin: 0 0 12px 0; font-size: 22px;">Confirm Remote Workstation Kick</h2>
                    <p style="color: #94a3b8; font-size: 14px; line-height: 1.6; margin: 0 0 18px 0;">
                      Client: <strong>%s</strong><br/>Terminal ID: <code>%s</code>
                    </p>
                    <form method="POST" action="/api/license/super/kick-client">
                      <input type="hidden" name="token" value="%s"/>
                      <input type="hidden" name="machineId" value="%s"/>
                      <button type="submit" style="background: #dc2626; color: #fff; border: 0; border-radius: 10px; padding: 12px 20px; font-size: 15px; font-weight: 700; cursor: pointer; width: 100%%;">
                        Confirm Kick &amp; Blacklist Workstation
                      </button>
                    </form>
                  </div>
                </body>
                </html>
                """.formatted(
                org.springframework.web.util.HtmlUtils.htmlEscape(company),
                org.springframework.web.util.HtmlUtils.htmlEscape(targetMachine),
                org.springframework.web.util.HtmlUtils.htmlEscape(tokenTrimmed),
                org.springframework.web.util.HtmlUtils.htmlEscape(targetMachine)
        );
    }

    @Transactional
    public String executeOneClickKick(String token, String rawMachine, String clientIp) {
        if (token == null || token.isBlank()) {
            return renderKickHtmlResponse(false, "Invalid Token", "Revocation token is missing.", null);
        }
        String tokenTrimmed = token.trim();
        String tokenHash = sha256Hex(tokenTrimmed);
        String machineId = rawMachine != null ? rawMachine.replace("-", "").toUpperCase(Locale.ROOT) : "";

        List<Map<String, Object>> tokenRows = jdbc.queryForList(
                "SELECT * FROM license_revocation_token WHERE token = ? OR token = ?", tokenHash, tokenTrimmed
        );
        if (tokenRows.isEmpty()) {
            return renderKickHtmlResponse(false, "Invalid Token", "This revocation token does not exist or has expired.", null);
        }

        Map<String, Object> tok = tokenRows.getFirst();
        if (tok.get("used_at") != null) {
            return renderKickHtmlResponse(false, "Already Executed", "This instance was already kicked on " + tok.get("used_at"), null);
        }

        Instant expiresAt = toInstant(tok.get("expires_at"));
        if (expiresAt != null && expiresAt.isBefore(Instant.now())) {
            return renderKickHtmlResponse(false, "Token Expired", "This revocation token has expired.", null);
        }

        String targetMachine = String.valueOf(tok.get("machine_id"));
        if (machineId.isBlank()) machineId = targetMachine;

        // Mark token used
        jdbc.update("UPDATE license_revocation_token SET used_at = CURRENT_TIMESTAMP, used_by_ip = ? WHERE token = ? OR token = ?",
                clientIp, tokenHash, tokenTrimmed);

        // Update or insert client registry record as BLOCKED
        int updated = jdbc.update(
                "UPDATE licensed_client_registry SET status = 'BLOCKED', is_purchased = false, kicked_at = CURRENT_TIMESTAMP, " +
                        "kick_reason = 'Terminated by Super Admin via Email/WhatsApp 1-click alert' " +
                        "WHERE machine_id = ? OR UPPER(REPLACE(machine_id, '-', '')) = UPPER(REPLACE(?, '-', ''))",
                targetMachine, targetMachine
        );
        if (updated == 0) {
            jdbc.update(
                    "INSERT INTO licensed_client_registry (company_name, machine_id, tier, max_users, annual_fee, valid_until, status, license_payload_enc, notes, is_purchased, kicked_at, kick_reason) " +
                            "VALUES (?, ?, 'NONE', 0, 0, CURRENT_TIMESTAMP, 'BLOCKED', 'BLOCKED', 'Blocked via Rogue Alert', false, CURRENT_TIMESTAMP, 'Terminated by Super Admin via 1-click alert')",
                    tok.getOrDefault("company_name", "Unlicensed Client"), targetMachine
            );
        }

        // Invalidate active auth sessions scoped strictly to users observed on the kicked workstation
        final String cleanTargetMachine = targetMachine.replace("-", "").toUpperCase(Locale.ROOT);
        runOptionalIsolated(() -> jdbc.update(
                "UPDATE client_user_telemetry SET is_active_now = false, last_logout_today = CURRENT_TIMESTAMP " +
                        "WHERE UPPER(REPLACE(machine_id, '-', '')) = ?", cleanTargetMachine));
        runOptionalIsolated(() -> jdbc.update(
                "DELETE FROM auth_session WHERE user_id IN (" +
                        "SELECT DISTINCT u.id FROM users u JOIN client_user_telemetry t ON LOWER(u.username) = LOWER(t.username) " +
                        "WHERE UPPER(REPLACE(t.machine_id, '-', '')) = ? AND UPPER(COALESCE(u.role, '')) <> 'SUPER_ADMIN')",
                cleanTargetMachine));

        return renderKickHtmlResponse(true, "Workstation Successfully Kicked & Blacklisted",
                "The target workstation has been remotely terminated and blacklisted. Any further attempt to run or connect will be rejected with an administrative lock.",
                targetMachine);
    }

    private String renderKickHtmlResponse(boolean success, String title, String message, String machineId) {
        String badgeColor = success ? "#10b981" : "#ef4444";
        String icon = success ? "✅" : "⚠️";
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  <title>Jasvi ERP - Remote Revocation Authority</title>
                </head>
                <body style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; background-color: #0b1120; color: #f8fafc; margin: 0; padding: 32px 16px; display: flex; justify-content: center; align-items: center; min-height: 80vh;">
                  <div style="max-width: 540px; width: 100%%; background: #1e293b; border-radius: 16px; border: 1px solid #334155; padding: 36px 28px; box-shadow: 0 20px 25px -5px rgba(0, 0, 0, 0.5); text-align: center;">
                    <div style="font-size: 48px; margin-bottom: 16px;">%s</div>
                    <h2 style="color: %s; margin: 0 0 12px 0; font-size: 22px;">%s</h2>
                    <p style="color: #94a3b8; font-size: 14px; line-height: 1.6; margin: 0 0 24px 0;">%s</p>
                    %s
                    <div style="margin-top: 32px; padding-top: 20px; border-top: 1px solid #334155; font-size: 12px; color: #64748b;">
                      Jasvi Industries • Master Licensor Security Node • Antigravity Ecosystem
                    </div>
                  </div>
                </body>
                </html>
                """.formatted(
                icon,
                badgeColor,
                org.springframework.web.util.HtmlUtils.htmlEscape(title == null ? "" : title),
                org.springframework.web.util.HtmlUtils.htmlEscape(message == null ? "" : message),
                machineId != null
                        ? "<div style=\"background: #0f172a; padding: 12px; border-radius: 8px; font-family: monospace; color: #38bdf8; font-size: 14px;\">Terminal ID: "
                        + org.springframework.web.util.HtmlUtils.htmlEscape(machineId) + "</div>"
                        : "");
    }

    /**
     * Decoupled from database transactions (Rule 10):
     * Dispatches the activation key automatically via WhatsApp (WAHA) and Email (SMTP).
     * If external networks or servers are unavailable, this will not roll back the license.
     */
    public Map<String, Object> dispatchLicenseChannels(Map<String, Object> client) {
        Map<String, Object> em = dispatchEmailChannel(client);
        Map<String, Object> wa = dispatchWhatsAppChannel(client);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("whatsappSent", wa.get("whatsappSent"));
        res.put("whatsappError", wa.get("whatsappError"));
        res.put("emailSent", em.get("emailSent"));
        res.put("emailError", em.get("emailError"));
        res.put("licenseKey", client.getOrDefault("license_payload_enc", client.getOrDefault("licensePayloadEnc", "")));
        return res;
    }

    public Map<String, Object> dispatchEmailChannel(Map<String, Object> client) {
        String email = client.get("email") != null ? String.valueOf(client.get("email")).trim() : "";
        String company = String.valueOf(client.getOrDefault("company_name", client.getOrDefault("companyName", "Valued Client")));
        String tier = String.valueOf(client.getOrDefault("tier", "ENTERPRISE"));
        String machineId = String.valueOf(client.getOrDefault("machine_id", client.getOrDefault("machineId", "")));
        String validUntil = String.valueOf(client.getOrDefault("valid_until", client.getOrDefault("validUntil", "")));
        String payload = String.valueOf(client.getOrDefault("license_payload_enc", client.getOrDefault("licensePayloadEnc", "")));

        boolean emailSent = false;
        String emailError = null;

        if (mailService != null && !email.isBlank()) {
            try {
                var templates = org.example.server.communication.ServerNotificationTemplateService.forJdbc(jdbc);
                String issuerBrand = getSetting("licensing.issuer_brand", templates.companyName() + " ERP");
                String supportEmail = templates.companySupportEmail();
                String baseName = company.replaceAll("[^a-zA-Z0-9_-]", "_");
                String filenameJlic = baseName + "-license.jlic";
                String filenameJson = baseName + "-license.json";
                byte[] jlicBytes = payload.getBytes(StandardCharsets.UTF_8);

                String kpiHtml = org.example.shared.communication.TokenTemplateEngine.kpiGridHtml(
                        "Digital License Credentials",
                        List.of(
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("Subscription Tier", tier, "Active Edition", "#0369a1"),
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("Valid Until", validUntil, "Expiration Date", "#15803d"),
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("Attachments", "2 Files", ".jlic & .json", "#0f172a")
                        ),
                        3
                );
                String detailHtml = org.example.shared.communication.TokenTemplateEngine.keyValueSectionHtml(
                        "Workstation Activation Binding",
                        "#0284c7",
                        List.of(
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Company Name", company, false),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Bound Machine ID", machineId, true, "#0369a1", "#e0f2fe"),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("License Package", filenameJlic, true),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Config Payload", filenameJson, true)
                        )
                );
                var rendered = templates.renderRichEmail(
                        "license_activation",
                        Map.of(
                                "CompanyName", company,
                                "Tier", tier,
                                "MachineId", machineId,
                                "ValidUntil", validUntil,
                                "JlicFilename", filenameJlic,
                                "JsonFilename", filenameJson,
                                "IssuerBrand", issuerBrand,
                                "SupportEmail", supportEmail
                        ),
                        new org.example.server.communication.ServerNotificationTemplateService.RichCardStyle(
                                "#0284c7", "#0369a1",
                                "OFFICIAL DIGITAL LICENSE DELIVERY",
                                tier.toUpperCase(Locale.ROOT),
                                "#0369a1",
                                issuerBrand + " Enterprise License Activation",
                                company + " • Machine ID " + machineId,
                                issuerBrand + " license activation files attached for " + company + " (valid until " + validUntil + ")",
                                List.of(
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("COMPANY", company),
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("TIER", tier),
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("VALID UNTIL", validUntil, "#15803d")
                                ),
                                List.of(kpiHtml, detailHtml),
                                List.of(),
                                issuerBrand + (supportEmail.isBlank() ? "" : " • Support: " + supportEmail),
                                null
                        )
                );

                var attJlic = new org.example.server.auth.SmtpMailService.Attachment(filenameJlic, "application/octet-stream", jlicBytes);
                var attJson = new org.example.server.auth.SmtpMailService.Attachment(filenameJson, "application/json", jlicBytes);
                mailService.sendBusiness(email, rendered.subject(), rendered.body(), List.of(attJlic, attJson));
                emailSent = true;
            } catch (Exception ex) {
                emailError = ex.getMessage();
                log.warn("Automated Email dispatch failed for client {}: {}", company, ex.getMessage());
            }
        } else if (email.isBlank()) {
            emailError = "No email address registered for client";
        } else {
            emailError = "SMTP Mail service not active on server";
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("emailSent", emailSent);
        res.put("emailError", emailError != null ? emailError : "");
        return res;
    }

    public Map<String, Object> dispatchWhatsAppChannel(Map<String, Object> client) {
        String phone = client.get("phone") != null ? String.valueOf(client.get("phone")).replaceAll("[^0-9]", "") : "";
        String email = client.get("email") != null ? String.valueOf(client.get("email")).trim() : "";
        String company = String.valueOf(client.getOrDefault("company_name", client.getOrDefault("companyName", "Valued Client")));
        String tier = String.valueOf(client.getOrDefault("tier", "ENTERPRISE"));
        String machineId = String.valueOf(client.getOrDefault("machine_id", client.getOrDefault("machineId", "")));
        String validUntil = String.valueOf(client.getOrDefault("valid_until", client.getOrDefault("validUntil", "")));
        String payload = String.valueOf(client.getOrDefault("license_payload_enc", client.getOrDefault("licensePayloadEnc", "")));

        boolean whatsappSent = false;
        String whatsappError = null;

        String baseName = company.replaceAll("[^a-zA-Z0-9_-]", "_");
        String filenameJlic = baseName + "-license.jlic";
        String filenameJson = baseName + "-license.json";
        byte[] jlicBytes = payload.getBytes(StandardCharsets.UTF_8);

        var templates = org.example.server.communication.ServerNotificationTemplateService.forJdbc(jdbc);
        String issuerBrand = getSetting("licensing.issuer_brand", templates.companyName() + " ERP");
        Map<String, String> waTokens = Map.of(
                "CompanyName", company,
                "Tier", tier,
                "MachineId", machineId,
                "ValidUntil", validUntil,
                "JlicFilename", filenameJlic,
                "JsonFilename", filenameJson,
                "IssuerBrand", issuerBrand,
                "SupportEmail", templates.companySupportEmail()
        );
        String caption = templates.renderWhatsapp("license_activation", waTokens);

        if (whatsappService != null && !phone.isBlank()) {
            try {
                // Send primary .jlic file via WhatsApp
                var resp1 = whatsappService.sendRawFile(phone, filenameJlic, "application/octet-stream", jlicBytes, caption);
                // Follow up with readable .json certificate
                var resp2 = whatsappService.sendRawFile(phone, filenameJson, "application/json", jlicBytes, "📄 Attached: Readable JSON license certificate copy for your IT records (" + filenameJson + ")");
                whatsappSent = (resp1 != null && resp1.success()) || (resp2 != null && resp2.success());
                if (!whatsappSent) {
                    // Fall back to clean text message if file sending fails
                    String fallbackText = caption + (!email.isBlank() ? "\n\n(Official license files have also been emailed to " + email + ")" : "");
                    var textResp = whatsappService.sendText(new WahaDtos.TextSendRequest(phone, fallbackText, null));
                    whatsappSent = textResp != null && textResp.success();
                    if (!whatsappSent && textResp != null) whatsappError = textResp.message();
                }
            } catch (Exception ex) {
                whatsappError = ex.getMessage();
                log.warn("Automated WhatsApp dispatch failed for client {}: {}", company, ex.getMessage());
            }
        } else if (phone.isBlank()) {
            whatsappError = "No phone number provided";
        } else {
            whatsappError = "WhatsApp service not active on server";
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("whatsappSent", whatsappSent);
        res.put("whatsappError", whatsappError != null ? whatsappError : "");
        return res;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> checkLeadStatus(String rawMachine) {
        if (rawMachine == null || rawMachine.isBlank()) return Map.of("status", "NONE");
        String machineId = rawMachine.replace("-", "").toUpperCase(Locale.ROOT);
        List<Map<String, Object>> clients = jdbc.queryForList(
                "SELECT id, company_name, machine_id, tier, valid_until, status, license_payload_enc " +
                        "FROM licensed_client_registry WHERE UPPER(REPLACE(machine_id, '-', '')) = ? ORDER BY id DESC LIMIT 1", machineId);
        List<Map<String, Object>> leads = jdbc.queryForList(
                "SELECT id, company_name, status, requested_tier, utr_reference, COALESCE(rejection_reason, '') rejection_reason, created_at, updated_at, reviewed_at " +
                        "FROM licensing_registration_lead WHERE UPPER(REPLACE(machine_id, '-', '')) = ? ORDER BY id DESC LIMIT 1", machineId);

        Map<String, Object> out = new LinkedHashMap<>();
        if (!clients.isEmpty()) {
            Map<String, Object> c = clients.getFirst();
            out.put("status", c.get("status"));
            out.put("companyName", c.get("company_name"));
            out.put("tier", c.get("tier"));
            out.put("licenseKey", extractLicenseKeyFromPayloadJson(c.get("license_payload_enc")));
            out.put("licensePayload", c.get("license_payload_enc"));
            out.put("validUntil", c.get("valid_until") != null ? String.valueOf(c.get("valid_until")) : "");
            if (!leads.isEmpty()) {
                Map<String, Object> l = leads.getFirst();
                out.put("leadId", l.get("id"));
                out.put("leadStatus", l.get("status"));
                out.put("requestedTier", l.get("requested_tier"));
                out.put("utrReference", l.get("utr_reference") != null ? l.get("utr_reference") : "");
                out.put("rejectionReason", l.get("rejection_reason") != null ? l.get("rejection_reason") : "");
                out.put("leadUpdatedAt", l.get("updated_at") != null ? String.valueOf(l.get("updated_at")) : "");
                out.put("reviewedAt", l.get("reviewed_at") != null ? String.valueOf(l.get("reviewed_at")) : "");
            }
            return out;
        }
        if (!leads.isEmpty()) {
            Map<String, Object> l = leads.getFirst();
            out.put("status", l.get("status"));
            out.put("leadStatus", l.get("status"));
            out.put("leadId", l.get("id"));
            out.put("companyName", l.get("company_name"));
            out.put("requestedTier", l.get("requested_tier"));
            out.put("utrReference", l.get("utr_reference") != null ? l.get("utr_reference") : "");
            out.put("rejectionReason", l.get("rejection_reason") != null ? l.get("rejection_reason") : "");
            out.put("leadUpdatedAt", l.get("updated_at") != null ? String.valueOf(l.get("updated_at")) : "");
            out.put("reviewedAt", l.get("reviewed_at") != null ? String.valueOf(l.get("reviewed_at")) : "");
            return out;
        }
        return Map.of("status", "UNREGISTERED");
    }

    private String extractLicenseKeyFromPayloadJson(Object rawPayload) {
        String payloadJson = nonEmptyString(rawPayload);
        if (payloadJson.isBlank()) return "";
        try {
            var node = objectMapper.readTree(payloadJson);
            if (node != null && node.hasNonNull("licenseKey")) {
                return node.get("licenseKey").asText("").trim();
            }
        } catch (Exception ignored) {}
        return "";
    }

    private String resolveMasterRegistryField(String column) {
        try {
            String hostClean = HardwareFingerprintUtil.getDisplayMachineId().replace("-", "").toUpperCase(Locale.ROOT);
            List<Map<String, Object>> masterClients = jdbc.queryForList(
                    "SELECT email, phone FROM licensed_client_registry " +
                            "WHERE UPPER(TRIM(company_name)) = 'JASVI INDUSTRIES' OR UPPER(REPLACE(machine_id, '-', '')) = ? " +
                            "ORDER BY id ASC LIMIT 1",
                    hostClean
            );
            if (!masterClients.isEmpty()) {
                Object val = masterClients.getFirst().get(column);
                if (val != null && !String.valueOf(val).isBlank()) {
                    return String.valueOf(val).trim();
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String resolveSuperAdminUserField(String column) {
        try {
            String col = "phone".equalsIgnoreCase(column) ? "phone" : "email";
            String queried = jdbc.queryForObject(
                    "SELECT " + col + " FROM users WHERE (LOWER(username) = 'superadmin' OR UPPER(COALESCE(role, '')) = 'SUPER_ADMIN') " +
                            "AND " + col + " IS NOT NULL AND BTRIM(" + col + ") <> '' ORDER BY id ASC LIMIT 1",
                    String.class
            );
            if (queried != null && !queried.isBlank()) {
                return queried.trim();
            }
        } catch (Exception ignored) {}
        return null;
    }

    String resolveSuperAdminEmail() {
        String email = resolveMasterRegistryField("email");
        if (email == null || email.isBlank()) {
            email = getSetting("licensing.superadmin_email", "").trim();
        }
        if (email == null || email.isBlank()) {
            email = resolveSuperAdminUserField("email");
        }
        return email != null ? email.trim() : "";
    }

    String resolveSuperAdminPhone() {
        String phone = resolveMasterRegistryField("phone");
        if (phone == null || phone.isBlank()) {
            phone = getSetting("licensing.superadmin_whatsapp", "").trim();
        }
        if (phone == null || phone.isBlank()) {
            phone = resolveSuperAdminUserField("phone");
        }
        return phone != null ? phone.replaceAll("[^0-9+]", "").trim() : "";
    }

    public String resolveMasterCloudUrl() {
        String masterUrl = System.getProperty("jasvi.licensing.master-url",
                System.getenv().getOrDefault("JASVI_LICENSING_MASTER_URL",
                        prodPublicUrl != null && !prodPublicUrl.isBlank() ? prodPublicUrl : "https://erp.jasviindustries.in")).trim();
        while (masterUrl.endsWith("/")) {
            masterUrl = masterUrl.substring(0, masterUrl.length() - 1);
        }
        return masterUrl;
    }

    private boolean isMasterCloudHost() {
        String env = deploymentEnv != null ? deploymentEnv.trim().toUpperCase(Locale.ROOT) : "LOCAL";
        if ("PROD".equals(env) || "PRODUCTION".equals(env) || "TEST".equals(env)) return true;
        if (requiresNewTx == null && System.getProperty("jasvi.licensing.master-url") == null) return true;
        String masterUrl = resolveMasterCloudUrl();
        if (masterUrl.isBlank()) return true;
        String company = getSetting("company.name", "");
        String selfPublic = resolveEffectiveServerPublicUrl();
        return "JASVI INDUSTRIES".equalsIgnoreCase(company) && selfPublic.equalsIgnoreCase(masterUrl);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> fetchRemoteMasterCatalogIfLocal() {
        if (isMasterCloudHost()) return Map.of();
        String masterUrl = resolveMasterCloudUrl();
        if (masterUrl.isBlank()) return Map.of();
        try {
            var http = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            var req = java.net.http.HttpRequest.newBuilder(java.net.URI.create(masterUrl + "/api/license/catalog"))
                    .timeout(Duration.ofSeconds(4))
                    .header("Accept", "application/json")
                    .GET().build();
            var resp = http.send(req, java.net.http.HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300 && resp.body() != null && !resp.body().isBlank()) {
                Map<String, Object> parsed = objectMapper.readValue(resp.body(), new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
                if (parsed != null && parsed.containsKey("plans")) {
                    return parsed;
                }
            }
        } catch (Exception ignored) {}
        return Map.of();
    }

    public void notifyAdminBootstrap(Map<String, Object> req, boolean alreadyRelayed) {
        if (req == null || req.isEmpty()) return;
        Map<String, Object> copy = new LinkedHashMap<>(req);
        Thread.ofVirtual().name("admin-bootstrap-notify").start(() -> {
            dispatchSuperAdminBootstrapAlert(copy);
            if (!alreadyRelayed) {
                relayPayloadToMasterIfLocal("/api/license/bootstrap-notice", copy);
            }
        });
    }

    void dispatchSuperAdminPurchaseRequestAlert(Map<String, Object> req, String requestType, String currentTier) {
        String superAdminEmail = resolveSuperAdminEmail();
        String superAdminPhone = resolveSuperAdminPhone();
        boolean canEmail = !superAdminEmail.isBlank() && (emailOutboxService != null || (mailService != null && mailService.isConfigured()));
        boolean canWhatsapp = !superAdminPhone.isBlank() && whatsappService != null;
        if (!canEmail && !canWhatsapp) return;

        String company = String.valueOf(req.getOrDefault("companyName", "Client Workstation")).trim();
        String machineId = String.valueOf(req.getOrDefault("machineId", "")).trim();
        String reqTier = String.valueOf(req.getOrDefault("requestedTier", "GOLD")).trim().toUpperCase(Locale.ROOT);
        String reqDays = String.valueOf(req.getOrDefault("requestedDays", "365")).trim();
        String contact = nonBlankOrDash(req.get("contactPerson"));
        String phone = nonBlankOrDash(req.get("phone"));
        String email = nonBlankOrDash(req.get("email"));
        String utr = nonBlankOrDash(req.get("utrReference"));
        double amount = req.get("paymentAmount") instanceof Number n ? n.doubleValue() : 0.0;
        String amountText = amount > 0
                ? java.text.NumberFormat.getCurrencyInstance(Locale.of("en", "IN")).format(amount)
                : "Pending / Quotation";
        var templates = org.example.server.communication.ServerNotificationTemplateService.forJdbc(jdbc);
        String issuerBrand = getSetting("licensing.issuer_brand", templates.companyName() + " ERP");
        String supportEmail = templates.companySupportEmail();
        Map<String, String> tokens = Map.ofEntries(
                Map.entry("CompanyName", company),
                Map.entry("MachineId", machineId),
                Map.entry("RequestType", requestType),
                Map.entry("CurrentTier", currentTier),
                Map.entry("RequestedTier", reqTier),
                Map.entry("RequestedDays", reqDays),
                Map.entry("ContactPerson", contact),
                Map.entry("Phone", phone),
                Map.entry("Email", email),
                Map.entry("AmountPaid", amountText),
                Map.entry("UtrReference", utr),
                Map.entry("IssuerBrand", issuerBrand)
        );

        if (canEmail) {
            try {
                String kpiHtml = org.example.shared.communication.TokenTemplateEngine.kpiGridHtml(
                        "Purchase / Upgrade Request Summary",
                        List.of(
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("Current Tier", currentTier, "Terminal Plan", "#475569"),
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("Requested Tier", reqTier, reqDays + " Days", "#0369a1"),
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("Declared Amount", amountText, utr, "#15803d")
                        ),
                        3
                );
                String metaRows = org.example.shared.communication.TokenTemplateEngine.keyValueSectionHtml(
                        "Client & Payment Particulars",
                        "#0369a1",
                        List.of(
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Company Name", company, false),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Machine Hardware ID", machineId, true, "#0369a1", "#e0f2fe"),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Request Type", requestType, false),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Contact Person", contact, false),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Phone / WhatsApp", phone, false),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Client Email", email, false),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("UTR / Settlement Ref", utr, true, "#15803d", "#dcfce7")
                        )
                );
                var rendered = templates.renderRichEmail(
                        "superadmin_purchase_request",
                        tokens,
                        new org.example.server.communication.ServerNotificationTemplateService.RichCardStyle(
                                "#0284c7", "#0369a1",
                                "PLATFORM LICENSING • INCOMING REQUEST",
                                requestType.toUpperCase(Locale.ROOT),
                                "#0369a1",
                                "License Request: " + company,
                                currentTier + " -> " + reqTier + " • Terminal " + machineId,
                                "License purchase request from " + company + " (" + currentTier + " -> " + reqTier + ", UTR: " + utr + ").",
                                List.of(
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("COMPANY", company),
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("REQUESTED PLAN", reqTier, "#0369a1"),
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("AMOUNT", amountText, "#15803d")
                                ),
                                List.of(kpiHtml, metaRows),
                                List.of(),
                                issuerBrand + (supportEmail.isBlank() ? "" : " • Support: " + supportEmail),
                                null
                        )
                );
                dispatchLicensingEmail(superAdminEmail, rendered.subject(), rendered.body(), machineId, "superadmin_purchase_request");
            } catch (Exception ex) {
                log.warn("Super Admin purchase request email failed for {}: {}", company, ex.getMessage());
            }
        }
        if (canWhatsapp) {
            try {
                String waMsg = templates.renderWhatsapp("superadmin_purchase_request", tokens);
                whatsappService.sendText(new WahaDtos.TextSendRequest(superAdminPhone, waMsg, null));
            } catch (Exception ex) {
                log.warn("Super Admin purchase request WhatsApp failed for {}: {}", company, ex.getMessage());
            }
        }
    }

    void dispatchClientLeadSubmissionReceipt(Map<String, Object> req, String requestType) {
        String email = nonEmptyString(req.get("email"));
        String phone = nonEmptyString(req.get("phone")).replaceAll("[^0-9+]", "");
        boolean canEmail = !email.isBlank() && (emailOutboxService != null || (mailService != null && mailService.isConfigured()));
        boolean canWhatsapp = !phone.isBlank() && whatsappService != null;
        if (!canEmail && !canWhatsapp) return;

        String company = String.valueOf(req.getOrDefault("companyName", "Client Workstation")).trim();
        String machineId = String.valueOf(req.getOrDefault("machineId", "")).trim();
        String leadId = nonBlankOrDash(req.get("leadId"));
        String reqTier = String.valueOf(req.getOrDefault("requestedTier", "GOLD")).trim().toUpperCase(Locale.ROOT);
        String reqDays = String.valueOf(req.getOrDefault("requestedDays", "365")).trim();
        String utr = nonBlankOrDash(req.get("utrReference"));
        double amount = req.get("paymentAmount") instanceof Number n ? n.doubleValue() : 0.0;
        String amountText = amount > 0
                ? java.text.NumberFormat.getCurrencyInstance(Locale.of("en", "IN")).format(amount)
                : "Pending / Quotation";
        String submittedAt = BusinessClock.formatTimestamp(BusinessClock.nowUtc());
        var templates = org.example.server.communication.ServerNotificationTemplateService.forJdbc(jdbc);
        String issuerBrand = getSetting("licensing.issuer_brand", templates.companyName() + " ERP");
        String supportEmail = templates.companySupportEmail();

        Map<String, String> tokens = Map.ofEntries(
                Map.entry("CompanyName", company),
                Map.entry("MachineId", machineId),
                Map.entry("LeadId", leadId),
                Map.entry("RequestType", requestType),
                Map.entry("RequestedTier", reqTier),
                Map.entry("RequestedDays", reqDays),
                Map.entry("AmountPaid", amountText),
                Map.entry("UtrReference", utr),
                Map.entry("SubmittedAt", submittedAt),
                Map.entry("IssuerBrand", issuerBrand),
                Map.entry("SupportEmail", supportEmail)
        );
        if (canEmail) {
            try {
                String kpiHtml = org.example.shared.communication.TokenTemplateEngine.kpiGridHtml(
                        "Submitted Request Receipt",
                        List.of(
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("Request ID", "#" + leadId, "Submitted", "#0369a1"),
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("Requested Plan", reqTier, reqDays + " Days", "#0284c7"),
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("UTR / Amount", utr, amountText, "#15803d")
                        ),
                        3
                );
                var rendered = templates.renderRichEmail(
                        "license_client_request_submitted",
                        tokens,
                        new org.example.server.communication.ServerNotificationTemplateService.RichCardStyle(
                                "#0284c7", "#0369a1",
                                "SUBSCRIPTION REQUEST SUBMITTED",
                                "AWAITING SUPER ADMIN REVIEW",
                                "#0369a1",
                                "License Request Received — " + company,
                                "Request #" + leadId + " • Machine ID " + machineId,
                                "Your subscription request (#" + leadId + ", UTR: " + utr + ") has been submitted for Super Admin review.",
                                List.of(
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("COMPANY", company),
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("REQUESTED PLAN", reqTier, "#0369a1"),
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("UTR / REF", utr, "#15803d")
                                ),
                                List.of(kpiHtml),
                                List.of(),
                                issuerBrand + (supportEmail.isBlank() ? "" : " • Support: " + supportEmail),
                                null
                        )
                );
                dispatchLicensingEmail(email, rendered.subject(), rendered.body(), machineId, "license_client_request_submitted");
            } catch (Exception ex) {
                log.warn("Client license receipt email failed for {}: {}", company, ex.getMessage());
            }
        }
        if (canWhatsapp) {
            try {
                String waMsg = templates.renderWhatsapp("license_client_request_submitted", tokens);
                whatsappService.sendText(new WahaDtos.TextSendRequest(phone, waMsg, null));
            } catch (Exception ex) {
                log.warn("Client license receipt WhatsApp failed for {}: {}", company, ex.getMessage());
            }
        }
    }

    Map<String, Object> dispatchClientLeadRejectionNotice(Map<String, Object> lead, String reason, String reviewedBy) {
        String email = nonEmptyString(lead.get("email"));
        String phone = nonEmptyString(lead.get("phone")).replaceAll("[^0-9+]", "");
        boolean emailSent = false;
        boolean whatsappSent = false;
        String company = String.valueOf(lead.getOrDefault("company_name", "Valued Client")).trim();
        String machineId = String.valueOf(lead.getOrDefault("machine_id", "")).trim();
        String leadId = nonBlankOrDash(lead.get("leadId") != null ? lead.get("leadId") : lead.get("id"));
        String reqTier = String.valueOf(lead.getOrDefault("requested_tier", "GOLD")).trim().toUpperCase(Locale.ROOT);
        String utr = nonBlankOrDash(lead.get("utr_reference"));
        String reviewedAt = BusinessClock.formatTimestamp(BusinessClock.nowUtc());
        var templates = org.example.server.communication.ServerNotificationTemplateService.forJdbc(jdbc);
        String issuerBrand = getSetting("licensing.issuer_brand", templates.companyName() + " ERP");
        String supportEmail = templates.companySupportEmail();

        Map<String, String> tokens = Map.ofEntries(
                Map.entry("CompanyName", company),
                Map.entry("MachineId", machineId),
                Map.entry("LeadId", leadId),
                Map.entry("RequestedTier", reqTier),
                Map.entry("UtrReference", utr),
                Map.entry("RejectionReason", reason),
                Map.entry("ReviewedBy", reviewedBy),
                Map.entry("ReviewedAt", reviewedAt),
                Map.entry("IssuerBrand", issuerBrand),
                Map.entry("SupportEmail", supportEmail)
        );
        if (!email.isBlank() && (emailOutboxService != null || (mailService != null && mailService.isConfigured()))) {
            try {
                String detailHtml = org.example.shared.communication.TokenTemplateEngine.keyValueSectionHtml(
                        "Review Decision Details",
                        "#dc2626",
                        List.of(
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Request ID", "#" + leadId, false),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Company", company, false),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Machine ID", machineId, true),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Requested Plan", reqTier, false),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("UTR / Ref", utr, true),
                                new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Rejection Reason", reason, false)
                        )
                );
                var rendered = templates.renderRichEmail(
                        "license_client_rejected",
                        tokens,
                        new org.example.server.communication.ServerNotificationTemplateService.RichCardStyle(
                                "#991b1b", "#dc2626",
                                "PLATFORM LICENSING • REQUEST DECLINED",
                                "REJECTED",
                                "#dc2626",
                                "License Request Not Approved — " + company,
                                "Request #" + leadId + " • Machine ID " + machineId,
                                "Your license request (#" + leadId + ") was declined: " + reason,
                                List.of(
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("COMPANY", company),
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("PLAN", reqTier),
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("UTR", utr, "#dc2626")
                                ),
                                List.of(detailHtml),
                                List.of(),
                                issuerBrand + (supportEmail.isBlank() ? "" : " • Support: " + supportEmail),
                                null
                        )
                );
                dispatchLicensingEmail(email, rendered.subject(), rendered.body(), machineId, "license_client_rejected");
                emailSent = true;
            } catch (Exception ex) {
                log.warn("Client license rejection email failed for {}: {}", company, ex.getMessage());
            }
        }
        if (!phone.isBlank() && whatsappService != null) {
            try {
                String waMsg = templates.renderWhatsapp("license_client_rejected", tokens);
                var resp = whatsappService.sendText(new WahaDtos.TextSendRequest(phone, waMsg, null));
                whatsappSent = resp != null && resp.success();
            } catch (Exception ex) {
                log.warn("Client license rejection WhatsApp failed for {}: {}", company, ex.getMessage());
            }
        }
        return Map.of("emailSent", emailSent, "whatsappSent", whatsappSent);
    }

    public void dispatchSuperAdminLeadActionConfirmation(
            Long leadId,
            boolean approved,
            Map<String, Object> record,
            Map<String, Object> clientDispatch,
            String rejectionReason,
            String reviewedBy
    ) {
        String superAdminEmail = resolveSuperAdminEmail();
        String superAdminPhone = resolveSuperAdminPhone();
        boolean canEmail = !superAdminEmail.isBlank() && (emailOutboxService != null || (mailService != null && mailService.isConfigured()));
        boolean canWhatsapp = !superAdminPhone.isBlank() && whatsappService != null;
        if (!canEmail && !canWhatsapp) return;

        String company = String.valueOf(record.getOrDefault("company_name", record.getOrDefault("companyName", "Client"))).trim();
        String machineId = String.valueOf(record.getOrDefault("machine_id", record.getOrDefault("machineId", ""))).trim();
        String tier = String.valueOf(record.getOrDefault("tier", record.getOrDefault("requested_tier", record.getOrDefault("requestedTier", "GOLD")))).trim().toUpperCase(Locale.ROOT);
        String validUntil = nonBlankOrDash(record.get("valid_until") != null ? record.get("valid_until") : record.get("validUntil"));
        String utr = nonBlankOrDash(record.get("utrReference") != null ? record.get("utrReference") : record.get("utr_reference"));
        boolean emSent = clientDispatch != null && Boolean.TRUE.equals(clientDispatch.get("emailSent"));
        boolean waSent = clientDispatch != null && Boolean.TRUE.equals(clientDispatch.get("whatsappSent"));
        String clientSummary = "Email: " + (emSent ? "Sent" : "Skipped") + " | WhatsApp: " + (waSent ? "Sent" : "Skipped");
        String decision = approved ? "APPROVED" : "REJECTED";
        String reasonText = approved ? "License issued & activated" : (rejectionReason == null || rejectionReason.isBlank() ? "No remarks specified" : rejectionReason.trim());
        String actor = (reviewedBy == null || reviewedBy.isBlank()) ? "Super Admin" : reviewedBy.trim();
        String reviewedAt = BusinessClock.formatTimestamp(BusinessClock.nowUtc());
        var templates = org.example.server.communication.ServerNotificationTemplateService.forJdbc(jdbc);
        String issuerBrand = getSetting("licensing.issuer_brand", templates.companyName() + " ERP");
        String supportEmail = templates.companySupportEmail();

        Map<String, String> tokens = Map.ofEntries(
                Map.entry("CompanyName", company),
                Map.entry("MachineId", machineId),
                Map.entry("LeadId", String.valueOf(leadId)),
                Map.entry("Decision", decision),
                Map.entry("RequestedTier", tier),
                Map.entry("ValidUntil", validUntil),
                Map.entry("UtrReference", utr),
                Map.entry("RejectionReason", reasonText),
                Map.entry("ClientDispatchSummary", clientSummary),
                Map.entry("ReviewedBy", actor),
                Map.entry("ReviewedAt", reviewedAt),
                Map.entry("IssuerBrand", issuerBrand)
        );
        if (canEmail) {
            try {
                String kpiHtml = org.example.shared.communication.TokenTemplateEngine.kpiGridHtml(
                        "Super Admin Decision Audit",
                        List.of(
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("Decision", decision, "Lead #" + leadId, approved ? "#15803d" : "#dc2626"),
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("Plan Tier", tier, validUntil, "#0369a1"),
                                new org.example.shared.communication.TokenTemplateEngine.KpiTile("Client Delivery", emSent || waSent ? "Notified" : "Pending", clientSummary, "#475569")
                        ),
                        3
                );
                var rendered = templates.renderRichEmail(
                        "superadmin_lead_action_confirmation",
                        tokens,
                        new org.example.server.communication.ServerNotificationTemplateService.RichCardStyle(
                                approved ? "#166534" : "#991b1b",
                                approved ? "#16a34a" : "#dc2626",
                                "SUPER ADMIN AUDIT CONFIRMATION",
                                decision,
                                approved ? "#16a34a" : "#dc2626",
                                "Lead #" + leadId + " " + decision + " — " + company,
                                "Processed by " + actor + " • " + reviewedAt,
                                "Confirmation: Lead #" + leadId + " for " + company + " marked " + decision + ".",
                                List.of(
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("COMPANY", company),
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("UTR / REF", utr),
                                        new org.example.shared.communication.TokenTemplateEngine.MetaColumn("CLIENT NOTIFY", clientSummary)
                                ),
                                List.of(kpiHtml),
                                List.of(),
                                issuerBrand + (supportEmail.isBlank() ? "" : " • Support: " + supportEmail),
                                null
                        )
                );
                dispatchLicensingEmail(superAdminEmail, rendered.subject(), rendered.body(), machineId, "superadmin_lead_action_confirmation");
            } catch (Exception ex) {
                log.warn("Super Admin lead confirmation email failed for {}: {}", company, ex.getMessage());
            }
        }
        if (canWhatsapp) {
            try {
                String waMsg = templates.renderWhatsapp("superadmin_lead_action_confirmation", tokens);
                whatsappService.sendText(new WahaDtos.TextSendRequest(superAdminPhone, waMsg, null));
            } catch (Exception ex) {
                log.warn("Super Admin lead confirmation WhatsApp failed for {}: {}", company, ex.getMessage());
            }
        }
    }

    void dispatchSuperAdminBootstrapAlert(Map<String, Object> req) {
        String superAdminEmail = resolveSuperAdminEmail();
        if (superAdminEmail.isBlank()) return;
        if (emailOutboxService == null && (mailService == null || !mailService.isConfigured())) return;

        String company = nonBlankOrDash(req.get("companyName"));
        String machineId = nonBlankOrDash(req.get("machineId"));
        String adminName = nonBlankOrDash(req.get("adminName"));
        String username = nonBlankOrDash(req.get("adminUsername"));
        String adminEmail = nonBlankOrDash(req.get("adminEmail"));
        String phone = nonBlankOrDash(req.get("phone"));
        String gstin = nonBlankOrDash(req.get("gstin"));
        var templates = org.example.server.communication.ServerNotificationTemplateService.forJdbc(jdbc);
        String issuerBrand = getSetting("licensing.issuer_brand", templates.companyName() + " ERP");
        String supportEmail = templates.companySupportEmail();

        try {
            String detailHtml = org.example.shared.communication.TokenTemplateEngine.keyValueSectionHtml(
                    "Workstation Onboarding Details",
                    "#15803d",
                    List.of(
                            new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Company Name", company, false),
                            new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Company GSTIN", gstin, true),
                            new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Machine Hardware ID", machineId, true, "#0369a1", "#e0f2fe"),
                            new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Primary Admin", adminName + " (" + username + ")", false),
                            new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Admin Email", adminEmail, false),
                            new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Contact Phone", phone, false)
                    )
            );
            var rendered = templates.renderRichEmail(
                    "superadmin_admin_bootstrap",
                    Map.of(
                            "CompanyName", company,
                            "MachineId", machineId,
                            "AdminName", adminName,
                            "Username", username,
                            "AdminEmail", adminEmail,
                            "Phone", phone,
                            "CompanyGstin", gstin,
                            "IssuerBrand", issuerBrand
                    ),
                    new org.example.server.communication.ServerNotificationTemplateService.RichCardStyle(
                            "#15803d", "#166534",
                            "WORKSTATION ONBOARDING • ADMIN CREATED",
                            "ADMIN ACTIVE",
                            "#15803d",
                            "New Licensed Admin Created: " + company,
                            adminName + " • Terminal " + machineId,
                            "Licensed workstation " + company + " (" + machineId + ") created primary Admin " + username + ".",
                            List.of(
                                    new org.example.shared.communication.TokenTemplateEngine.MetaColumn("COMPANY", company),
                                    new org.example.shared.communication.TokenTemplateEngine.MetaColumn("ADMIN", username),
                                    new org.example.shared.communication.TokenTemplateEngine.MetaColumn("MACHINE ID", machineId, "#0369a1")
                            ),
                            List.of(detailHtml),
                            List.of(),
                            issuerBrand + (supportEmail.isBlank() ? "" : " • Support: " + supportEmail),
                            null
                    )
            );
            dispatchLicensingEmail(superAdminEmail, rendered.subject(), rendered.body(), machineId, "superadmin_admin_bootstrap");
        } catch (Exception ex) {
            log.warn("Super Admin bootstrap alert email failed for {}: {}", company, ex.getMessage());
        }
    }

    private void dispatchLicensingEmail(String recipient, String subject, String body, String machineId, String templateKey) {
        if (emailOutboxService != null) {
            emailOutboxService.sendWithOutbox(new org.example.server.communication.EmailOutboxService.OutboxSendRequest(
                    recipient, null, null, subject, body,
                    List.of(), null, null, null, "LICENSE", null, machineId, templateKey
            ));
        } else if (mailService != null && mailService.isConfigured()) {
            mailService.sendBusiness(recipient, subject, body);
        }
    }

    private boolean relaySelfRegisterToMasterIfLocal(Map<String, Object> payload) {
        return relayPayloadToMasterIfLocal("/api/license/self-register", payload);
    }

    private boolean relayPayloadToMasterIfLocal(String endpointPath, Map<String, Object> payload) {
        if (isMasterCloudHost()) return false;
        String masterUrl = resolveMasterCloudUrl();
        if (masterUrl.isBlank()) return false;
        try {
            String machineId = String.valueOf(payload.getOrDefault("machineId", HardwareFingerprintUtil.getDisplayMachineId()))
                    .replace("-", "").toUpperCase(Locale.ROOT);
            long ts = Instant.now().getEpochSecond();
            String sig = LicenseHeartbeatSigner.sign(machineId, ts);
            var http = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            var req = java.net.http.HttpRequest.newBuilder(java.net.URI.create(masterUrl + endpointPath))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("X-Jasvi-Relayed", "1")
                    .header(LicenseHeartbeatSigner.HEADER_TIMESTAMP, Long.toString(ts))
                    .header(LicenseHeartbeatSigner.HEADER_SIGNATURE, sig)
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload), StandardCharsets.UTF_8))
                    .build();
            var resp = http.send(req, java.net.http.HttpResponse.BodyHandlers.discarding());
            return resp.statusCode() >= 200 && resp.statusCode() < 300;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void runAfterTxCommitAsync(String threadName, Runnable task) {
        Runnable launcher = () -> Thread.ofVirtual().name(threadName).start(task);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    launcher.run();
                }
            });
        } else {
            launcher.run();
        }
    }

    private static String nonBlankOrDash(Object raw) {
        if (raw == null) return "-";
        String s = String.valueOf(raw).trim();
        return s.isBlank() || "null".equalsIgnoreCase(s) ? "-" : s;
    }

    private String getSetting(String key, String fallback) {
        try {
            List<String> values = jdbc.query("SELECT setting_value FROM application_setting WHERE setting_key = ?",
                    (row, idx) -> row.getString(1), key);
            return values.isEmpty() || values.getFirst() == null || values.getFirst().isBlank()
                    ? fallback : values.getFirst().trim();
        } catch (Exception e) {
            return fallback;
        }
    }

    private void saveSetting(String key, Object value) {
        if (value == null) return;
        String str = String.valueOf(value).trim();
        jdbc.update("""
                INSERT INTO application_setting (setting_key, setting_value)
                VALUES (?, ?)
                ON CONFLICT (setting_key) DO UPDATE SET setting_value = EXCLUDED.setting_value
                """, key, str);
    }
}

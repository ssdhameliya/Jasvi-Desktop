package org.example.server.whatsapp;

import org.example.server.audit.AuditService;
import org.example.server.documents.CanonicalDocumentService;
import org.example.server.persistence.JpaNativeRepository;
import org.example.server.persistence.entity.WhatsappSenderChannelEntity;
import org.example.server.persistence.repository.WhatsappSenderChannelRepository;
import org.example.server.security.CurrentUser;
import org.example.server.support.SupportDtos;
import org.example.server.support.SupportService;
import org.example.server.util.BusinessClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;

@Service
public class BusinessWhatsappService {
    private static final Logger log = LoggerFactory.getLogger(BusinessWhatsappService.class);

    private final WahaApiClient wahaClient;
    private final WhatsappSenderChannelRepository channelRepo;
    private final JpaNativeRepository jdbc;
    private final CanonicalDocumentService canonicalDocs;
    private final SupportService supportService;
    private final AuditService audit;
    private final TransactionTemplate requiresNewTx;

    public BusinessWhatsappService(
            WahaApiClient wahaClient,
            WhatsappSenderChannelRepository channelRepo,
            JpaNativeRepository jdbc,
            CanonicalDocumentService canonicalDocs,
            SupportService supportService,
            AuditService audit,
            PlatformTransactionManager transactionManager) {
        this.wahaClient = wahaClient;
        this.channelRepo = channelRepo;
        this.jdbc = jdbc;
        this.canonicalDocs = canonicalDocs;
        this.supportService = supportService;
        this.audit = audit;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    private String getSetting(String key, String def) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT setting_value FROM application_setting WHERE setting_key=?", key);
            if (!rows.isEmpty() && rows.getFirst().get("setting_value") != null) {
                return Objects.toString(rows.getFirst().get("setting_value"), def);
            }
        } catch (Exception ignored) {}
        return def;
    }

    private void updateSetting(String key, String value) {
        requiresNewTx.executeWithoutResult(status -> {
            jdbc.update(
                    "INSERT INTO application_setting (setting_key, setting_value, updated_at) " +
                            "VALUES (?, ?, CURRENT_TIMESTAMP) " +
                            "ON CONFLICT (setting_key) DO UPDATE SET setting_value=EXCLUDED.setting_value, updated_at=CURRENT_TIMESTAMP",
                    key, value == null ? "" : value);
        });
    }

    private Long getSettingLong(String key, Long def) {
        try {
            String val = getSetting(key, "");
            if (val != null && !val.isBlank()) return Long.parseLong(val.trim());
        } catch (Exception ignored) {}
        return def;
    }

    @Transactional(readOnly = true)
    public WahaDtos.DepartmentRoutingDto getDepartmentRouting() {
        Long defId = getSettingLong("whatsapp.channel.default_id", null);
        if (defId == null || defId <= 0) {
            defId = channelRepo.findFirstByIsDefaultTrueAndIsActiveTrue()
                    .map(WhatsappSenderChannelEntity::getId)
                    .orElse(null);
        }
        Long salesId = getSettingLong("whatsapp.channel.sales_id", 0L);
        Long purchaseId = getSettingLong("whatsapp.channel.purchase_id", 0L);
        Long quoteId = getSettingLong("whatsapp.channel.quotation_id", 0L);
        return new WahaDtos.DepartmentRoutingDto(defId, salesId, purchaseId, quoteId);
    }

    @Transactional
    public void saveDepartmentRouting(WahaDtos.DepartmentRoutingDto dto) {
        if (dto == null) return;
        if (dto.defaultChannelId() != null && dto.defaultChannelId() > 0) {
            updateSetting("whatsapp.channel.default_id", String.valueOf(dto.defaultChannelId()));
            setDefaultChannel(dto.defaultChannelId());
        }
        updateSetting("whatsapp.channel.sales_id", String.valueOf(dto.salesChannelId() == null ? 0L : dto.salesChannelId()));
        updateSetting("whatsapp.channel.purchase_id", String.valueOf(dto.purchaseChannelId() == null ? 0L : dto.purchaseChannelId()));
        updateSetting("whatsapp.channel.quotation_id", String.valueOf(dto.quotationChannelId() == null ? 0L : dto.quotationChannelId()));

        audit.logChange("SETTING", 0, "WHATSAPP_ROUTING_UPDATED",
                "WhatsApp department routing updated", "DepartmentRouting", "",
                "Default=" + dto.defaultChannelId() + ", Sales=" + dto.salesChannelId() +
                ", Purchase=" + dto.purchaseChannelId() + ", Quotation=" + dto.quotationChannelId());
    }

    @Transactional(readOnly = true)
    public WahaDtos.WahaSettingsDto getSettings() {
        String endpoint = getSetting("whatsapp.waha.endpoint", "http://localhost:3000");
        String apiKey = getSetting("whatsapp.waha.api_key", "");
        boolean enabled = "true".equalsIgnoreCase(getSetting("whatsapp.enabled", "true"));
        Long defaultChannelId = null;
        try {
            String ch = getSetting("whatsapp.default_channel_id", "");
            if (!ch.isBlank()) defaultChannelId = Long.parseLong(ch.trim());
        } catch (Exception ignored) {}

        if (defaultChannelId == null) {
            defaultChannelId = channelRepo.findFirstByIsDefaultTrueAndIsActiveTrue()
                    .map(WhatsappSenderChannelEntity::getId)
                    .orElse(null);
        }

        String disconnectedMessage = getSetting("whatsapp.waha.disconnected_message", "");
        return new WahaDtos.WahaSettingsDto(endpoint, apiKey, enabled, defaultChannelId, disconnectedMessage);
    }

    @Transactional
    public void saveSettings(WahaDtos.WahaSettingsDto dto) {
        if (dto == null) return;
        if (dto.endpoint() != null && !dto.endpoint().isBlank()) {
            updateSetting("whatsapp.waha.endpoint", dto.endpoint().trim());
        }
        if (dto.apiKey() != null && !dto.apiKey().isBlank()) {
            updateSetting("whatsapp.waha.api_key", dto.apiKey().trim());
        }
        updateSetting("whatsapp.enabled", String.valueOf(dto.enabled()));
        updateSetting("whatsapp.waha.enabled", String.valueOf(dto.enabled()));

        if (dto.disconnectedMessage() != null) {
            updateSetting("whatsapp.waha.disconnected_message", dto.disconnectedMessage().trim());
        }

        if (dto.defaultChannelId() != null) {
            updateSetting("whatsapp.default_channel_id", String.valueOf(dto.defaultChannelId()));
            setDefaultChannel(dto.defaultChannelId());
        }

        audit.logChange("SETTING", 0, "WHATSAPP_CONFIG_UPDATED",
                "WhatsApp server configuration updated", "Endpoint", "", dto.endpoint());
    }

    public List<WahaDtos.ChannelDto> listChannels() {
        List<WhatsappSenderChannelEntity> entities = requiresNewTx.execute(status -> {
            try {
                // Purge dummy placeholder channels with blank phone number
                List<WhatsappSenderChannelEntity> all = channelRepo.findAll();
                for (var c : all) {
                    if (c.getPhoneNumber() == null || c.getPhoneNumber().isBlank() || "PRIMARY_WHATSAPP".equalsIgnoreCase(c.getChannelCode())) {
                        channelRepo.delete(c);
                    }
                }

                List<Map<String, Object>> lookupSenders = jdbc.queryForList(
                        "SELECT lookup_value, description FROM lookup_master " +
                        "WHERE (UPPER(lookup_type) = 'WHATSAPP_SENDER' OR UPPER(lookup_type) = 'WHATSAPP SENDERS' OR UPPER(lookup_type) = 'WHATSAPP_SENDERS') AND is_active = 1");
                for (Map<String, Object> r : lookupSenders) {
                    if (r.get("lookup_value") != null) {
                        String phone = r.get("lookup_value").toString().trim();
                        String desc = r.get("description") != null ? r.get("description").toString().trim() : "WhatsApp Sender";
                        if (!phone.isBlank()) {
                            String digits = phone.replaceAll("[^0-9]", "");
                            String channelCode = "WHA_" + digits;
                            var existing = channelRepo.findByChannelCode(channelCode);
                            if (existing.isPresent()) {
                                WhatsappSenderChannelEntity ch = existing.get();
                                ch.setIsActive(true);
                                ch.setPhoneNumber(phone);
                                if (ch.getDisplayName() == null || ch.getDisplayName().isBlank()) {
                                    ch.setDisplayName(desc.isBlank() ? ("WhatsApp " + phone) : desc);
                                }
                                channelRepo.save(ch);
                            } else {
                                WhatsappSenderChannelEntity newCh = new WhatsappSenderChannelEntity();
                                newCh.setChannelCode(channelCode);
                                newCh.setDisplayName(desc.isBlank() ? ("WhatsApp " + phone) : desc);
                                newCh.setPhoneNumber(phone);
                                newCh.setSessionName("session_" + (digits.isBlank() ? "default" : digits));
                                newCh.setIsActive(true);
                                newCh.setIsDefault(channelRepo.count() == 0);
                                channelRepo.save(newCh);
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}

            return channelRepo.findAllByIsActiveTrueOrderByIsDefaultDescDisplayNameAsc().stream()
                    .filter(c -> c.getPhoneNumber() != null && !c.getPhoneNumber().isBlank())
                    .toList();
        });
        if (entities == null) entities = List.of();

        // Check live session statuses outside DB transactions so WAHA HTTP I/O never holds DB locks (Rule 10)
        WahaDtos.WahaSettingsDto settings = getSettings();
        Map<String, String> sessionStatuses = new HashMap<>();
        try {
            List<WahaDtos.SessionStatus> liveSessions = wahaClient.getSessions(settings.endpoint(), settings.apiKey());
            for (WahaDtos.SessionStatus s : liveSessions) {
                if (s.name() != null) sessionStatuses.put(s.name().toLowerCase(Locale.ROOT), s.status());
            }
        } catch (Exception ignored) {}

        final List<WhatsappSenderChannelEntity> loaded = entities;
        List<WahaDtos.ChannelDto> updatedDtos = requiresNewTx.execute(status -> {
            List<WahaDtos.ChannelDto> dtos = new ArrayList<>(loaded.size());
            for (WhatsappSenderChannelEntity ch : loaded) {
                boolean dirty = false;
                if (ch.getSessionName() == null || "default".equalsIgnoreCase(ch.getSessionName())) {
                    String d = ch.getPhoneNumber() != null ? ch.getPhoneNumber().replaceAll("[^0-9]", "") : "";
                    if (!d.isBlank()) {
                        ch.setSessionName("session_" + d);
                        dirty = true;
                    }
                }
                String sessKey = ch.getSessionName() == null ? "" : ch.getSessionName().toLowerCase(Locale.ROOT);
                String liveStatus = sessionStatuses.get(sessKey);
                if (liveStatus != null && !liveStatus.equalsIgnoreCase(ch.getConnectionStatus())) {
                    ch.setConnectionStatus(liveStatus.toUpperCase(Locale.ROOT));
                    dirty = true;
                }
                if (dirty) channelRepo.save(ch);
                dtos.add(toChannelDto(ch));
            }
            return dtos;
        });
        return updatedDtos != null ? updatedDtos : List.of();
    }

    @Transactional
    public WahaDtos.ChannelDto saveChannel(WahaDtos.ChannelSaveRequest req) {
        if (req == null) throw new IllegalArgumentException("Channel request cannot be null");
        if (req.displayName() == null || req.displayName().isBlank()) {
            throw new IllegalArgumentException("Display name is required");
        }

        WhatsappSenderChannelEntity entity;
        if (req.id() != null && req.id() > 0) {
            entity = channelRepo.findById(req.id())
                    .orElseThrow(() -> new IllegalArgumentException("Channel not found: " + req.id()));
        } else {
            entity = new WhatsappSenderChannelEntity();
            String code = req.channelCode();
            if (code == null || code.isBlank()) {
                code = "WA_" + System.currentTimeMillis();
            }
            entity.setChannelCode(code.trim().toUpperCase(Locale.ROOT));
        }

        entity.setDisplayName(req.displayName().trim());
        entity.setPhoneNumber(req.phoneNumber() == null ? "" : req.phoneNumber().trim());
        entity.setSessionName((req.sessionName() == null || req.sessionName().isBlank()) ? "default" : req.sessionName().trim());
        if (req.isActive() != null) entity.setIsActive(req.isActive());

        if (Boolean.TRUE.equals(req.isDefault())) {
            // Unset other defaults
            jdbc.update("UPDATE whatsapp_sender_channel SET is_default = false WHERE id <> ?",
                    entity.getId() == null ? -1L : entity.getId());
            entity.setIsDefault(true);
        } else if (entity.getId() == null) {
            // If first channel, make it default
            long count = channelRepo.count();
            if (count == 0) entity.setIsDefault(true);
        }

        entity = channelRepo.save(entity);
        if (entity.getIsDefault()) {
            updateSetting("whatsapp.default_channel_id", String.valueOf(entity.getId()));
        }

        return toChannelDto(entity);
    }

    @Transactional
    public void deleteChannel(Long id) {
        if (id == null) return;
        WhatsappSenderChannelEntity entity = channelRepo.findById(id).orElse(null);
        if (entity != null) {
            entity.setIsActive(false);
            entity.setIsDefault(false);
            channelRepo.save(entity);
        }
    }

    @Transactional
    public void setDefaultChannel(Long id) {
        if (id == null) return;
        jdbc.update("UPDATE whatsapp_sender_channel SET is_default = false");
        jdbc.update("UPDATE whatsapp_sender_channel SET is_default = true WHERE id = ?", id);
        updateSetting("whatsapp.default_channel_id", String.valueOf(id));
    }

    public WahaDtos.HealthResponse testConnection() {
        WahaDtos.WahaSettingsDto settings = getSettings();
        WahaDtos.HealthResponse health = wahaClient.ping(settings.endpoint(), settings.apiKey());
        if (health != null && !health.connected()) {
            return new WahaDtos.HealthResponse(
                    false,
                    normalizeErrorMessage(health.message()),
                    health.serverVersion(),
                    health.sessions());
        }
        return health;
    }

    public WahaDtos.HealthResponse startDockerEngine() {
        WahaDtos.HealthResponse current = testConnection();
        if (current != null && current.connected()) {
            return current;
        }
        String endpoint = getSettings().endpoint();

        CommandOutcome verCheck = runDockerCommand(5, "docker", "--version");
        if (!verCheck.ok()) {
            return new WahaDtos.HealthResponse(
                    false,
                    "Docker CLI is not installed or accessible on the server host (" + endpoint + "). "
                            + "Detail: " + verCheck.detail()
                            + "\n\nOn Oracle UAT/Linux, run scripts/linux/setup-waha.sh with sudo to install Docker and start the WAHA container.",
                    "",
                    List.of());
        }

        CommandOutcome daemonCheck = runDockerCommand(6, "docker", "info", "--format", "{{.ServerVersion}}");
        if (!daemonCheck.ok()) {
            String lower = daemonCheck.detail().toLowerCase(Locale.ROOT);
            String guidance = lower.contains("permission denied")
                    ? "Server process user does not have permission to access /var/run/docker.sock. "
                            + "Run scripts/linux/setup-waha.sh as root/sudo on the server host to start WAHA (container auto-restarts on boot)."
                    : lower.contains("cannot connect") || lower.contains("is the docker daemon running")
                    ? "Docker daemon is not running on the server host (" + endpoint + "). Start Docker and retry."
                    : "Docker engine check failed: " + daemonCheck.detail();
            return new WahaDtos.HealthResponse(false, guidance, "", List.of());
        }

        CommandOutcome inspect = runDockerCommand(5, "docker", "inspect", "waha");
        CommandOutcome action = inspect.ok()
                ? runDockerCommand(20, "docker", "start", "waha")
                : runDockerCommand(45,
                        "docker", "run", "-d", "--name", "waha", "-p", "3000:3000", "--restart", "always",
                        "-v", "waha_sessions:/app/.sessions",
                        "-e", "WAHA_NO_API_KEY=true",
                        "-e", "WAHA_DASHBOARD_NO_PASSWORD=true",
                        "-e", "WHATSAPP_SWAGGER_NO_PASSWORD=true",
                        resolveWahaImage());
        if (!action.ok()) {
            return new WahaDtos.HealthResponse(
                    false,
                    "Failed to launch WAHA Docker container on server (" + endpoint + "): " + action.detail(),
                    "",
                    List.of());
        }

        WahaDtos.HealthResponse health = testConnection();
        for (int attempt = 0; attempt < 12 && (health == null || !health.connected()); attempt++) {
            try {
                Thread.sleep(1000);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                break;
            }
            health = testConnection();
        }
        return health != null ? health : new WahaDtos.HealthResponse(
                false,
                "WAHA container started but did not respond on " + endpoint + " within 12 seconds.",
                "",
                List.of());
    }

    private static String resolveWahaImage() {
        String osArch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        return (osArch.contains("arm") || osArch.contains("aarch64")) ? "devlikeapro/waha:arm" : "devlikeapro/waha";
    }

    private record CommandOutcome(boolean ok, String detail) {}

    private CommandOutcome runDockerCommand(int timeoutSeconds, String... command) {
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            String output = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).trim();
            boolean finished = p.waitFor(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                return new CommandOutcome(false, "Timed out after " + timeoutSeconds + "s" + (output.isBlank() ? "" : ": " + output));
            }
            return p.exitValue() == 0
                    ? new CommandOutcome(true, output)
                    : new CommandOutcome(false, output.isBlank() ? ("exit code " + p.exitValue()) : output);
        } catch (Exception ex) {
            return new CommandOutcome(false, ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        }
    }

    public WahaDtos.QrResponse getQrCode(String sessionName) {
        WahaDtos.WahaSettingsDto settings = getSettings();
        String session = (sessionName == null || sessionName.isBlank()) ? "default" : sessionName.trim();
        WahaDtos.QrResponse qr = wahaClient.getQrCode(settings.endpoint(), settings.apiKey(), session);
        if (qr != null && (qr.qrImageBase64() == null || qr.qrImageBase64().isBlank())
                && ("OFFLINE".equalsIgnoreCase(qr.status()) || "FAILED".equalsIgnoreCase(qr.status()))) {
            return new WahaDtos.QrResponse(
                    qr.session(),
                    qr.qrImageBase64(),
                    qr.status(),
                    normalizeErrorMessage(qr.message()));
        }
        return qr;
    }

    public WahaDtos.SendResponse sendDocument(WahaDtos.DocumentSendRequest req) {
        if (req == null) return new WahaDtos.SendResponse(false, "WhatsApp send request is missing.", "", "", "");
        WahaDtos.WahaSettingsDto settings = getSettings();
        if (!settings.enabled()) {
            return new WahaDtos.SendResponse(false, "WhatsApp integration is currently disabled in Settings.", "", "", "");
        }

        List<PhoneTarget> targets;
        try {
            targets = parsePhoneTargets(req.recipientPhone());
        } catch (IllegalArgumentException ex) {
            return new WahaDtos.SendResponse(false, ex.getMessage(), "", "", "");
        }
        String normalizedRecipients = targets.stream().map(PhoneTarget::displayPhone).reduce((a, b) -> a + ", " + b).orElse("");
        WhatsappSenderChannelEntity channel = resolveChannelForDocument(req.documentType(), req.channelId());

        String companyName = org.example.server.communication.ServerNotificationTemplateService.forJdbc(jdbc).companyName();
        String canonicalType = mapDocumentType(req.documentType());

        CanonicalDocumentService.Rendered rendered = null;
        String filename = null;
        String caption = null;
        SignatureAsset sigAsset = resolveWhatsappSignatureAsset();
        String plainText = null;
        String prepError = null;
        try {
            if (canonicalType != null && req.documentNumber() != null && !req.documentNumber().isBlank()) {
                rendered = canonicalDocs.render(canonicalType, req.documentNumber().trim(), "pdf");
                filename = rendered.fileName() != null && !rendered.fileName().isBlank()
                        ? rendered.fileName()
                        : (req.documentNumber().trim() + ".pdf");
                caption = (req.customMessage() != null && !req.customMessage().isBlank())
                        ? req.customMessage()
                        : ("Dear Customer,\n\nPlease find attached your " + canonicalType.replace('_', ' ') +
                        " #" + req.documentNumber().trim() + " from " + companyName + ".\n\nThank you for your business!");
            } else {
                plainText = (req.customMessage() != null && !req.customMessage().isBlank())
                        ? req.customMessage()
                        : ("Notification from " + companyName);
            }
        } catch (Exception e) {
            log.error("Failed to render WhatsApp document: {}", e.getMessage(), e);
            prepError = "Failed to send: " + e.getMessage();
        }

        WahaDtos.SendResponse response;
        boolean anySent = false;
        if (prepError != null) {
            response = new WahaDtos.SendResponse(false, normalizeErrorMessage(prepError), "", channel.getChannelCode(), normalizedRecipients);
        } else {
            final CanonicalDocumentService.Rendered docPayload = rendered;
            final String finalFilename = filename;
            final String finalCaption = caption;
            final SignatureAsset finalSigAsset = sigAsset;
            final String finalText = plainText;
            DispatchAggregate aggregate = dispatchToTargets(targets, channel, normalizedRecipients, target -> {
                WahaDtos.SendResponse r;
                if (docPayload != null) {
                    r = wahaClient.sendFile(settings.endpoint(), settings.apiKey(),
                            channel.getSessionName(), target.chatId(), finalFilename, "application/pdf", docPayload.bytes(), finalCaption);
                } else {
                    r = wahaClient.sendText(settings.endpoint(), settings.apiKey(),
                            channel.getSessionName(), target.chatId(), finalText);
                }
                if (r.success() && finalSigAsset != null) {
                    try {
                        wahaClient.sendFile(settings.endpoint(), settings.apiKey(),
                                channel.getSessionName(), target.chatId(),
                                finalSigAsset.filename(), finalSigAsset.mimetype(), finalSigAsset.bytes(), "Authorized Signature");
                    } catch (Exception ignored) {}
                }
                return r;
            });
            anySent = aggregate.anySent();
            response = aggregate.response();
        }

        String auditSubject = formatDocumentAuditSubject(req.dispatchLabel(), req.documentNumber(), req.customMessage());
        recordDocumentCommunicationAuditWithSubject(req.documentType(), req.documentId(), normalizedRecipients,
                auditSubject, response.success(), response.success() ? null : response.message(), anySent);

        return response;
    }

    String normalizeErrorMessage(String msg) {
        if (msg == null || msg.isBlank()) return msg;
        String customMsg = getSetting("whatsapp.waha.disconnected_message", "");
        if (!customMsg.isBlank() && isDisconnectedOrAuthError(msg)) {
            return customMsg;
        }
        return msg;
    }

    private record PhoneTarget(String displayPhone, String chatId) {}

    private record DispatchAggregate(WahaDtos.SendResponse response, boolean anySent) {}

    @FunctionalInterface
    private interface TargetSender {
        WahaDtos.SendResponse send(PhoneTarget target) throws Exception;
    }

    private DispatchAggregate dispatchToTargets(
            List<PhoneTarget> targets,
            WhatsappSenderChannelEntity channel,
            String normalizedRecipients,
            TargetSender sender) {
        List<String> sentPhones = new ArrayList<>();
        List<String> failedDetails = new ArrayList<>();
        String firstMessageId = "";
        String singleSuccessMsg = "";
        String singleErrorMsg = "";

        for (PhoneTarget target : targets) {
            WahaDtos.SendResponse singleResp;
            try {
                singleResp = sender.send(target);
            } catch (Exception e) {
                log.error("Failed to dispatch WhatsApp to {}: {}", target.displayPhone(), e.getMessage(), e);
                singleResp = new WahaDtos.SendResponse(false, "Failed to send: " + e.getMessage(), "", channel.getChannelCode(), target.displayPhone());
            }
            if (singleResp != null && singleResp.success()) {
                sentPhones.add(target.displayPhone());
                if (firstMessageId.isBlank() && singleResp.messageId() != null) {
                    firstMessageId = singleResp.messageId();
                }
                if (singleSuccessMsg.isBlank() && singleResp.message() != null) {
                    singleSuccessMsg = singleResp.message();
                }
            } else {
                String rawErr = singleResp != null && singleResp.message() != null && !singleResp.message().isBlank()
                        ? singleResp.message()
                        : "WhatsApp delivery failed";
                String effectiveErr = normalizeErrorMessage(rawErr);
                if (singleErrorMsg.isBlank()) singleErrorMsg = effectiveErr;
                failedDetails.add(target.displayPhone() + ": " + effectiveErr);
            }
        }

        boolean anySent = !sentPhones.isEmpty();
        boolean allSuccess = failedDetails.isEmpty() && anySent;
        String finalMsg;
        if (allSuccess) {
            finalMsg = targets.size() == 1
                    ? (singleSuccessMsg.isBlank() ? "Sent via " + channel.getDisplayName() : singleSuccessMsg)
                    : "Delivered to " + sentPhones.size() + " recipients via " + channel.getDisplayName();
        } else if (targets.size() == 1) {
            finalMsg = singleErrorMsg;
        } else if (anySent) {
            finalMsg = "Delivered to " + sentPhones.size() + "/" + targets.size() + " (" + String.join(", ", sentPhones)
                    + "). Failed for: " + String.join("; ", failedDetails);
        } else {
            finalMsg = String.join("; ", failedDetails);
        }

        return new DispatchAggregate(
                new WahaDtos.SendResponse(allSuccess, finalMsg, firstMessageId, channel.getChannelCode(), normalizedRecipients),
                anySent
        );
    }

    static boolean isDisconnectedOrAuthError(String msg) {
        if (msg == null) return false;
        String lower = msg.toLowerCase(Locale.ROOT);
        return lower.contains("not connected")
                || lower.contains("authentication")
                || lower.contains("unauthorized")
                || lower.contains("not paired")
                || lower.contains("does not exist")
                || lower.contains("session stopped")
                || lower.contains("session not found")
                || lower.contains("session is")
                || lower.contains("still initializing")
                || lower.contains("starting")
                || lower.contains("offline")
                || lower.contains("not running")
                || lower.contains("not responding")
                || lower.contains("container")
                || lower.contains("timed out")
                || lower.contains("refused")
                || lower.contains("307")
                || lower.contains("401")
                || lower.contains("403")
                || lower.contains("422")
                || lower.contains("502")
                || lower.contains("503")
                || lower.contains("504")
                || lower.contains("login")
                || lower.contains("unreachable")
                || lower.contains("connection error")
                || lower.contains("failed to send");
    }

    public WahaDtos.SendResponse sendRawFile(String recipientPhone, String filename, String mimetype, byte[] fileBytes, String caption) {
        if (recipientPhone == null || recipientPhone.isBlank()) {
            return new WahaDtos.SendResponse(false, "Recipient phone is required", "", "", "");
        }
        WahaDtos.WahaSettingsDto settings = getSettings();
        if (!settings.enabled()) {
            return new WahaDtos.SendResponse(false, "WhatsApp integration is currently disabled in Settings.", "", "", "");
        }
        WhatsappSenderChannelEntity channel = resolveChannel(null);
        String chatId = formatChatId(recipientPhone);
        WahaDtos.SendResponse response = wahaClient.sendFile(settings.endpoint(), settings.apiKey(),
                channel.getSessionName(), chatId, filename, mimetype, fileBytes, caption);
        if (!response.success()) {
            String customMsg = getSetting("whatsapp.waha.disconnected_message", "");
            if (!customMsg.isBlank() && isDisconnectedOrAuthError(response.message())) {
                response = new WahaDtos.SendResponse(false, customMsg, response.messageId(), channel.getChannelCode(), recipientPhone);
            }
        }
        recordDocumentCommunicationAudit("LICENSE", 0, recipientPhone, filename, response.success(), response.success() ? null : response.message());
        return response;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordDocumentCommunicationAudit(String entityType, Integer entityId, String recipientPhone,
                                                 String docNumber, boolean success, String errorMessage) {
        recordDocumentCommunicationAudit(entityType, entityId, recipientPhone, docNumber, success, errorMessage, success);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordDocumentCommunicationAudit(String entityType, Integer entityId, String recipientPhone,
                                                 String docNumber, boolean success, String errorMessage, boolean markDocumentSent) {
        recordDocumentCommunicationAuditWithSubject(
                entityType,
                entityId,
                recipientPhone,
                "WhatsApp: " + (docNumber != null ? docNumber : "Direct Message"),
                success,
                errorMessage,
                markDocumentSent
        );
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordDocumentCommunicationAuditWithSubject(String entityType, Integer entityId, String recipientPhone,
                                                            String subject, boolean success, String errorMessage, boolean markDocumentSent) {
        try {
            requiresNewTx.executeWithoutResult(txStatus -> {
                String status = success ? "SENT" : "FAILED";
                String username = "SYSTEM";
                try { username = CurrentUser.require().username(); } catch (Exception ignored) {}

                String resolvedType = entityType != null ? entityType.toUpperCase(Locale.ROOT) : "COMMUNICATION";
                int resolvedId = entityId != null ? entityId : 0;

                jdbc.update("INSERT INTO communication_log (entity_type, entity_id, channel, recipient, subject, status, error_message, created_by, created_at) " +
                                "VALUES (?, ?, 'WHATSAPP', ?, ?, ?, ?, ?, ?)",
                        resolvedType, resolvedId, recipientPhone,
                        subject,
                        status, errorMessage, username, BusinessClock.nowUtcText());

                if (markDocumentSent && resolvedId > 0) {
                    if ("SALE".equalsIgnoreCase(resolvedType) || "SALES_INVOICE".equalsIgnoreCase(resolvedType)) {
                        jdbc.update("UPDATE sales_header SET whatsapp_sent = 1 WHERE id = ?", resolvedId);
                    } else if ("QUOTATION".equalsIgnoreCase(resolvedType)) {
                        jdbc.update("UPDATE quotation_header SET whatsapp_sent = 1 WHERE id = ?", resolvedId);
                    }
                }
            });
        } catch (Exception logEx) {
            log.warn("Failed to write communication audit log for WhatsApp: {}", logEx.getMessage());
        }
    }

    static String formatDocumentAuditSubject(String dispatchLabel, String docNumber, String customMessage) {
        String docRef = (docNumber != null && !docNumber.isBlank()) ? docNumber.trim() : "Direct Message";
        String label = dispatchLabel == null ? "" : dispatchLabel.trim();
        if (label.isBlank() && customMessage != null && !customMessage.isBlank()) {
            String lower = customMessage.toLowerCase(Locale.ROOT);
            if (lower.contains("payment receipt") || lower.contains("payment confirmation")) label = "Payment Receipt";
            else if (lower.contains("remittance advice") || lower.contains("payment remittance")) label = "Remittance Advice";
            else if (lower.contains("refund settlement") || lower.contains("refund advice")) label = "Refund Advice";
        }
        String lowerLabel = label.toLowerCase(Locale.ROOT);
        if (!label.isBlank()
                && !lowerLabel.equals("tax invoice")
                && !lowerLabel.equals("sales invoice")
                && !lowerLabel.equals("purchase order")
                && !lowerLabel.equals("quotation")
                && !lowerLabel.equals("document")
                && !lowerLabel.equals("communication")) {
            return "WhatsApp (" + label + "): " + docRef;
        }
        return "WhatsApp: " + docRef;
    }

    public WahaDtos.SendResponse sendText(WahaDtos.TextSendRequest req) {
        if (req == null) return new WahaDtos.SendResponse(false, "WhatsApp send request is missing.", "", "", "");
        WahaDtos.WahaSettingsDto settings = getSettings();
        if (!settings.enabled()) {
            return new WahaDtos.SendResponse(false, "WhatsApp integration is currently disabled in Settings.", "", "", "");
        }

        List<PhoneTarget> targets;
        try {
            targets = parsePhoneTargets(req.recipientPhone());
        } catch (IllegalArgumentException ex) {
            return new WahaDtos.SendResponse(false, ex.getMessage(), "", "", "");
        }
        String normalizedRecipients = targets.stream().map(PhoneTarget::displayPhone).reduce((a, b) -> a + ", " + b).orElse("");
        WhatsappSenderChannelEntity channel = resolveChannelForDocument(null, req.channelId());

        final SignatureAsset finalSigAsset = resolveWhatsappSignatureAsset();
        DispatchAggregate aggregate = dispatchToTargets(targets, channel, normalizedRecipients, target -> {
            WahaDtos.SendResponse r = wahaClient.sendText(settings.endpoint(), settings.apiKey(),
                    channel.getSessionName(), target.chatId(), req.message());
            if (r.success() && finalSigAsset != null) {
                try {
                    wahaClient.sendFile(settings.endpoint(), settings.apiKey(),
                            channel.getSessionName(), target.chatId(),
                            finalSigAsset.filename(), finalSigAsset.mimetype(), finalSigAsset.bytes(), "Authorized Signature");
                } catch (Exception ignored) {}
            }
            return r;
        });
        WahaDtos.SendResponse response = aggregate.response();

        recordTextCommunicationAudit(normalizedRecipients, response.success(), response.success() ? null : response.message());

        return response;
    }

    private record SignatureAsset(String filename, String mimetype, byte[] bytes) {}

    private SignatureAsset resolveWhatsappSignatureAsset() {
        if (!"true".equalsIgnoreCase(getSetting("email.signature.attachToWhatsapp", "false"))) {
            return null;
        }
        String sigRef = getSetting("email.signature.image", "").trim();
        if (sigRef.isBlank()) {
            return null;
        }
        try {
            if (sigRef.startsWith("server-resource:") && jdbc != null) {
                String resKey = sigRef.substring("server-resource:".length()).trim();
                List<Map<String, Object>> rows = jdbc.queryForList(
                        "SELECT COALESCE(file_name, 'signature.png') AS file_name, " +
                                "COALESCE(content_type, 'image/png') AS content_type, content " +
                                "FROM server_resource WHERE resource_type = 'BUSINESS_ASSET' AND resource_key = ? LIMIT 1",
                        resKey);
                if (!rows.isEmpty()) {
                    Object rawBytes = rows.getFirst().get("content");
                    if (rawBytes instanceof byte[] bytes && bytes.length > 0) {
                        String fname = Objects.toString(rows.getFirst().get("file_name"), "Signature.png");
                        String mime = Objects.toString(rows.getFirst().get("content_type"), "image/png");
                        return new SignatureAsset(
                                fname.isBlank() ? "Signature.png" : fname,
                                mime.isBlank() ? "image/png" : mime,
                                bytes);
                    }
                }
                return null;
            }
            java.nio.file.Path p = java.nio.file.Path.of(sigRef);
            if (java.nio.file.Files.isRegularFile(p) && java.nio.file.Files.isReadable(p)) {
                byte[] bytes = java.nio.file.Files.readAllBytes(p);
                if (bytes.length > 0) {
                    String fname = p.getFileName().toString();
                    String lower = fname.toLowerCase(Locale.ROOT);
                    String mime = (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) ? "image/jpeg" : "image/png";
                    return new SignatureAsset(fname, mime, bytes);
                }
            }
        } catch (Exception ex) {
            log.warn("Could not resolve WhatsApp signature asset ({}): {}", sigRef, ex.getMessage());
        }
        return null;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordTextCommunicationAudit(String recipientPhone, boolean success, String errorMessage) {
        try {
            requiresNewTx.executeWithoutResult(txStatus -> {
                String status = success ? "SENT" : "FAILED";
                String username = "SYSTEM";
                try { username = CurrentUser.require().username(); } catch (Exception ignored) {}

                jdbc.update("INSERT INTO communication_log (entity_type, entity_id, channel, recipient, subject, status, error_message, created_by, created_at) " +
                                "VALUES ('WHATSAPP_MESSAGE', 0, 'WHATSAPP', ?, 'Direct WhatsApp Message', ?, ?, ?, ?)",
                        recipientPhone, status, errorMessage, username, BusinessClock.nowUtcText());
            });
        } catch (Exception logEx) {
            log.warn("Failed to record text communication log: {}", logEx.getMessage());
        }
    }

    public WhatsappSenderChannelEntity resolveChannelForDocument(String docType, Long explicitChannelId) {
        if (explicitChannelId != null && explicitChannelId > 0) {
            var ch = channelRepo.findById(explicitChannelId).filter(WhatsappSenderChannelEntity::getIsActive);
            if (ch.isPresent()) return ch.get();
        }

        String type = docType != null ? docType.toUpperCase(Locale.ROOT) : "";
        Long deptChannelId = switch (type) {
            case "SALE", "SALES", "SALES_INVOICE", "DELIVERY_CHALLAN" -> getSettingLong("whatsapp.channel.sales_id", 0L);
            case "PURCHASE", "PURCHASE_ORDER", "VENDOR_PO" -> getSettingLong("whatsapp.channel.purchase_id", 0L);
            case "QUOTATION", "QUOTE", "ESTIMATE" -> getSettingLong("whatsapp.channel.quotation_id", 0L);
            default -> 0L;
        };

        if (deptChannelId != null && deptChannelId > 0) {
            var ch = channelRepo.findById(deptChannelId).filter(WhatsappSenderChannelEntity::getIsActive);
            if (ch.isPresent()) {
                return ch.get();
            }
        }

        return resolveDefaultChannel();
    }

    private WhatsappSenderChannelEntity resolveChannel(Long channelId) {
        if (channelId != null && channelId > 0) {
            return channelRepo.findById(channelId)
                    .filter(WhatsappSenderChannelEntity::getIsActive)
                    .orElseGet(this::resolveDefaultChannel);
        }
        return resolveDefaultChannel();
    }

    private WhatsappSenderChannelEntity resolveDefaultChannel() {
        WahaDtos.WahaSettingsDto settings = getSettings();
        Map<String, String> liveStatusMap = new HashMap<>();
        try {
            List<WahaDtos.SessionStatus> liveList = wahaClient.getSessions(settings.endpoint(), settings.apiKey());
            for (var s : liveList) {
                if (s.name() != null) {
                    liveStatusMap.put(s.name().toLowerCase(Locale.ROOT), s.status());
                }
            }
        } catch (Exception ignored) {}

        String activeSender = getSetting("whatsapp.active_sender_number", "");
        String targetPhone = "";
        WhatsappSenderChannelEntity preferred = null;

        if (!activeSender.isBlank()) {
            String trimmed = activeSender.trim();
            try {
                List<Map<String, Object>> rows = jdbc.queryForList(
                        "SELECT lookup_value FROM lookup_master WHERE UPPER(lookup_type) = 'WHATSAPP_SENDER' AND is_active = 1 AND (UPPER(lookup_code) = UPPER(?) OR BTRIM(lookup_value) = ?)",
                        trimmed, trimmed);
                if (!rows.isEmpty() && rows.getFirst().get("lookup_value") != null) {
                    targetPhone = Objects.toString(rows.getFirst().get("lookup_value"), "").trim();
                }
            } catch (Exception ignored) {}
            if (targetPhone.isBlank()) {
                targetPhone = trimmed;
            }

            String digits = targetPhone.replaceAll("[^0-9]", "");
            var matching = channelRepo.findFirstByPhoneNumberAndIsActiveTrue(targetPhone);
            if (matching.isPresent()) {
                preferred = matching.get();
            } else if (!digits.isBlank()) {
                for (var ch : channelRepo.findAllByIsActiveTrueOrderByIsDefaultDescDisplayNameAsc()) {
                    String chDigits = ch.getPhoneNumber() == null ? "" : ch.getPhoneNumber().replaceAll("[^0-9]", "");
                    if (!chDigits.isBlank() && (chDigits.equals(digits) || chDigits.endsWith(digits) || digits.endsWith(chDigits))) {
                        preferred = ch;
                        break;
                    }
                }
            }

            if (preferred == null) {
                var byCode = channelRepo.findByChannelCode(trimmed);
                if (byCode.isPresent() && byCode.get().getIsActive()) preferred = byCode.get();
            }
        }

        if (preferred == null) {
            var defChannel = channelRepo.findFirstByIsDefaultTrueAndIsActiveTrue();
            if (defChannel.isPresent()) {
                preferred = defChannel.get();
            }
        }

        // Live Health Check: If preferred channel's session is actively WORKING in WAHA, use it
        if (preferred != null) {
            String status = liveStatusMap.get(preferred.getSessionName().toLowerCase(Locale.ROOT));
            if ("WORKING".equalsIgnoreCase(status)) {
                return preferred;
            }
        }

        // Live Auto-Fallback: If preferred is not WORKING (STARTING/FAILED/STOPPED),
        // automatically route dispatch to any active channel that IS WORKING
        for (var ch : channelRepo.findAllByIsActiveTrueOrderByIsDefaultDescDisplayNameAsc()) {
            String status = liveStatusMap.get(ch.getSessionName().toLowerCase(Locale.ROOT));
            if ("WORKING".equalsIgnoreCase(status)) {
                log.info("Live auto-fallback: Routing WhatsApp dispatch through working channel '{}' ({})",
                        ch.getDisplayName(), ch.getPhoneNumber());
                return ch;
            }
        }

        // If no working channel found, auto-initialize preferred in WAHA if missing and return
        if (preferred != null) {
            String status = liveStatusMap.get(preferred.getSessionName().toLowerCase(Locale.ROOT));
            if (status == null || "STOPPED".equalsIgnoreCase(status) || "FAILED".equalsIgnoreCase(status)) {
                try {
                    wahaClient.startSession(settings.endpoint(), settings.apiKey(), preferred.getSessionName());
                } catch (Exception ignored) {}
            }
            return preferred;
        }

        final String fallbackPhone = targetPhone;
        var activeList = channelRepo.findAllByIsActiveTrueOrderByIsDefaultDescDisplayNameAsc();
        if (!activeList.isEmpty()) {
            return activeList.getFirst();
        }
        var anyList = channelRepo.findAll();
        if (!anyList.isEmpty()) {
            return anyList.getFirst();
        }
        WhatsappSenderChannelEntity fallback = new WhatsappSenderChannelEntity();
        fallback.setId(1L);
        fallback.setChannelCode("DEFAULT");
        fallback.setDisplayName("Default WhatsApp");
        fallback.setSessionName("default");
        fallback.setPhoneNumber(fallbackPhone);
        fallback.setIsDefault(true);
        fallback.setIsActive(true);
        return fallback;
    }

    public static List<String> parseRecipientPhones(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String token : raw.split("[;,]")) {
            String trimmed = token == null ? "" : token.trim();
            if (!trimmed.isEmpty()) {
                unique.add(trimmed);
            }
        }
        return List.copyOf(unique);
    }

    private static List<PhoneTarget> parsePhoneTargets(String raw) {
        List<String> tokens = parseRecipientPhones(raw);
        if (tokens.isEmpty()) {
            throw new IllegalArgumentException("Recipient phone number is required");
        }
        Map<String, PhoneTarget> uniqueByChatId = new LinkedHashMap<>();
        for (String phone : tokens) {
            String chatId = formatChatId(phone);
            uniqueByChatId.putIfAbsent(chatId, new PhoneTarget(phone, chatId));
        }
        return List.copyOf(uniqueByChatId.values());
    }

    public static String formatChatId(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Recipient phone number is required");
        }
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        if (digits.length() == 10) {
            digits = "91" + digits;
        } else if (digits.length() == 11 && (digits.startsWith("6") || digits.startsWith("7") || digits.startsWith("8") || digits.startsWith("9"))) {
            throw new IllegalArgumentException("Invalid mobile number '" + raw.trim() + "': Indian mobile numbers must have 10 digits (or 12 digits with country code 91). Found 11 digits.");
        }
        if (digits.length() < 10 || digits.length() > 15) {
            throw new IllegalArgumentException("Invalid phone number format: " + raw);
        }
        return digits.endsWith("@c.us") ? digits : digits + "@c.us";
    }

    private String mapDocumentType(String type) {
        if (type == null || type.isBlank()) return null;
        String upper = type.trim().toUpperCase(Locale.ROOT);
        return switch (upper) {
            case "SALE", "SALES", "SALES_INVOICE", "INVOICE" -> "SALES_INVOICE";
            case "PURCHASE", "PURCHASE_INVOICE" -> "PURCHASE_INVOICE";
            case "QUOTE", "QUOTATION" -> "QUOTATION";
            case "SALES_RETURN", "CREDIT_NOTE" -> "SALES_RETURN";
            case "PURCHASE_RETURN", "DEBIT_NOTE" -> "PURCHASE_RETURN";
            case "PAYMENT", "PAYMENT_RECEIPT" -> "PAYMENT_RECEIPT";
            case "DELIVERY_CHALLAN" -> "DELIVERY_CHALLAN";
            default -> upper;
        };
    }

    private WahaDtos.ChannelDto toChannelDto(WhatsappSenderChannelEntity e) {
        return new WahaDtos.ChannelDto(
                e.getId(),
                e.getChannelCode(),
                e.getDisplayName(),
                e.getPhoneNumber(),
                e.getSessionName(),
                Boolean.TRUE.equals(e.getIsDefault()),
                Boolean.TRUE.equals(e.getIsActive()),
                e.getConnectionStatus(),
                e.getCreatedAt() != null ? e.getCreatedAt().toString() : "",
                e.getUpdatedAt() != null ? e.getUpdatedAt().toString() : ""
        );
    }
}

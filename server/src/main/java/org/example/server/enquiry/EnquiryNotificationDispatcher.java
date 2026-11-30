package org.example.server.enquiry;

import org.example.server.auth.SmtpMailService;
import org.example.server.communication.EmailOutboxService;
import org.example.server.communication.ServerNotificationTemplateService;
import org.example.server.persistence.JpaNativeRepository;
import org.example.shared.communication.TokenTemplateEngine;
import org.example.server.whatsapp.BusinessWhatsappService;
import org.example.server.whatsapp.WahaDtos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Rule 10 Compliant External Alert Dispatcher.
 * Fires strictly AFTER PostgreSQL transaction commit on a Java 25 Virtual Thread
 * so outbound WAHA WhatsApp and SMTP Email calls never hold DB locks or roll back enquiries.
 * All branding, contact lines, and message templates resolve dynamically from Settings via
 * {@link ServerNotificationTemplateService} and {@code NotificationTemplateCatalog}.
 */
@Component
public class EnquiryNotificationDispatcher {
    private static final Logger log = LoggerFactory.getLogger(EnquiryNotificationDispatcher.class);

    private final JpaNativeRepository jdbc;
    private final ObjectProvider<BusinessWhatsappService> whatsappProvider;
    private final ObjectProvider<EmailOutboxService> emailOutboxProvider;
    private final ServerNotificationTemplateService templateService;
    private final String deploymentEnvironment;
    private final String publicUrlLocal;
    private final String publicUrlUat;
    private final String publicUrlProd;

    public EnquiryNotificationDispatcher(
            JpaNativeRepository jdbc,
            ObjectProvider<BusinessWhatsappService> whatsappProvider,
            ObjectProvider<EmailOutboxService> emailOutboxProvider,
            @Value("${dse.deployment.environment:LOCAL}") String deploymentEnvironment,
            @Value("${dse.public-url.local:http://localhost:58080}") String publicUrlLocal,
            @Value("${dse.public-url.uat:https://api-uat.jasviindustries.in}") String publicUrlUat,
            @Value("${dse.public-url.prod:https://api.jasviindustries.in}") String publicUrlProd) {
        this.jdbc = jdbc;
        this.whatsappProvider = whatsappProvider;
        this.emailOutboxProvider = emailOutboxProvider;
        this.templateService = ServerNotificationTemplateService.forJdbc(jdbc);
        this.deploymentEnvironment = deploymentEnvironment == null ? "LOCAL" : deploymentEnvironment.trim().toUpperCase(Locale.ROOT);
        this.publicUrlLocal = cleanUrl(publicUrlLocal, "http://localhost:58080");
        this.publicUrlUat = cleanUrl(publicUrlUat, "https://api-uat.jasviindustries.in");
        this.publicUrlProd = cleanUrl(publicUrlProd, "https://api.jasviindustries.in");
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onEnquirySubmitted(EnquiryDtos.EnquirySubmittedEvent event) {
        if (event == null) return;
        Thread.ofVirtual().name("enquiry-alert-" + event.enquiryId()).start(() -> dispatchAll(event));
    }

    private void dispatchAll(EnquiryDtos.EnquirySubmittedEvent e) {
        List<AdminRecipient> admins = loadActiveAdminRecipients();
        if (admins.isEmpty()) {
            log.warn("Website enquiry {} saved, but no active ADMIN or SUPER_ADMIN users have phone/email configured.", e.enquiryNo());
        }

        CompanySettingsInfo company = loadCompanySettingsInfo();
        Map<String, String> tokens = buildTemplateTokens(e, company);

        dispatchWhatsappAlerts(e, admins, tokens);
        dispatchEmailAlerts(e, admins, company, tokens);
    }

    private void dispatchWhatsappAlerts(EnquiryDtos.EnquirySubmittedEvent e, List<AdminRecipient> admins, Map<String, String> tokens) {
        BusinessWhatsappService wa = whatsappProvider == null ? null : whatsappProvider.getIfAvailable();
        if (wa == null) return;

        Set<String> targetPhones = new LinkedHashSet<>();
        for (AdminRecipient admin : admins) {
            String p = safe(admin.phone()).trim();
            if (!p.isBlank()) targetPhones.add(p);
        }
        if (targetPhones.isEmpty()) {
            targetPhones.addAll(resolveFallbackAdminPhones());
        }
        Set<String> sentPhones = new LinkedHashSet<>();
        if (!targetPhones.isEmpty()) {
            String body = templateService.renderWhatsapp("enquiry_admin_alert", tokens);
            for (String phone : targetPhones) {
                if (!sentPhones.add(normalizeDigits(phone))) continue;
                try {
                    WahaDtos.SendResponse resp = wa.sendText(new WahaDtos.TextSendRequest(phone, body, null));
                    boolean ok = resp == null || resp.success();
                    String err = ok ? null : safe(resp.message());
                    recordWhatsappAudit(e.enquiryId(), e.enquiryNo(), phone, ok, err, false);
                } catch (Exception ex) {
                    log.warn("WhatsApp alert failed for {} ({}): {}", phone, e.enquiryNo(), ex.getMessage());
                    recordWhatsappAudit(e.enquiryId(), e.enquiryNo(), phone, false, ex.getMessage(), false);
                }
            }
        } else {
            log.warn("Admin WhatsApp alert for {} skipped: no admin phone or company phone configured.", e.enquiryNo());
        }

        dispatchClientWhatsappAck(wa, e, tokens, sentPhones);
    }

    private void dispatchClientWhatsappAck(
            BusinessWhatsappService wa,
            EnquiryDtos.EnquirySubmittedEvent e,
            Map<String, String> tokens,
            Set<String> alreadyNotifiedPhones) {
        if (!isClientAckWhatsappEnabled()) return;
        String visitorPhone = safe(e.phone());
        String digits = normalizeDigits(visitorPhone);
        if (digits.length() < 10 || !alreadyNotifiedPhones.add(digits)) {
            return;
        }
        try {
            String ackTemplateKey = isFeedbackSubmission(e) ? "feedback_client_ack" : "enquiry_client_ack";
            String ackBody = templateService.renderWhatsapp(ackTemplateKey, tokens);
            if (ackBody == null || ackBody.isBlank()) return;
            WahaDtos.SendResponse resp = wa.sendText(new WahaDtos.TextSendRequest(visitorPhone, ackBody, null));
            boolean ok = resp == null || resp.success();
            String err = ok ? null : safe(resp.message());
            recordWhatsappAudit(e.enquiryId(), e.enquiryNo(), visitorPhone, ok, err, true);
        } catch (Exception ex) {
            log.warn("Visitor WhatsApp ack failed for {} ({}): {}", visitorPhone, e.enquiryNo(), ex.getMessage());
            recordWhatsappAudit(e.enquiryId(), e.enquiryNo(), visitorPhone, false, ex.getMessage(), true);
        }
    }

    private void recordWhatsappAudit(long enquiryId, String enquiryNo, String phone, boolean success, String errorMessage, boolean visitorAck) {
        if (jdbc == null) return;
        String now = org.example.server.util.BusinessClock.nowUtcText();
        String status = success ? "SENT" : "FAILED";
        boolean isFeedbackNo = safe(enquiryNo).toUpperCase(Locale.ROOT).startsWith("FBK/")
                || safe(enquiryNo).toUpperCase(Locale.ROOT).startsWith("FDB/");
        String subjectPrefix = visitorAck
                ? (isFeedbackNo ? "Feedback Acknowledgement: " : "Enquiry Acknowledgement: ")
                : (isFeedbackNo ? "Feedback Alert: " : "Enquiry Alert: ");
        try {
            jdbc.update("INSERT INTO communication_log (entity_type, entity_id, channel, recipient, subject, status, error_message, created_by, created_at) " +
                    "VALUES ('ENQUIRY', ?, 'WHATSAPP', ?, ?, ?, ?, 'SYSTEM', ?)",
                    enquiryId, phone, subjectPrefix + enquiryNo, status, errorMessage, now);
        } catch (Exception ignored) {}
        try {
            String detail = visitorAck
                    ? (success
                        ? "Visitor WhatsApp acknowledgement sent to " + phone
                        : "Visitor WhatsApp acknowledgement failed for " + phone + (safe(errorMessage).isBlank() ? "" : ": " + safe(errorMessage)))
                    : (success
                        ? "WhatsApp alert dispatched to " + phone
                        : "WhatsApp alert failed for " + phone + (safe(errorMessage).isBlank() ? "" : ": " + safe(errorMessage)));
            String action = visitorAck
                    ? (success ? "CLIENT_WHATSAPP_SENT" : "CLIENT_WHATSAPP_FAILED")
                    : (success ? "WHATSAPP_SENT" : "WHATSAPP_FAILED");
            jdbc.update("INSERT INTO enquiry_activity(enquiry_id, action_type, detail, actor_username, created_at) VALUES (?,?,?,?,?)",
                    enquiryId, action, detail, "WAHA", now);
        } catch (Exception ignored) {}
    }

    private List<String> resolveFallbackAdminPhones() {
        Set<String> phones = new LinkedHashSet<>();
        if (jdbc == null) return List.of();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT setting_value FROM application_setting WHERE setting_key IN ('whatsapp.alert.recipient', 'notification.admin_phone', 'company.phone') AND TRIM(setting_value) <> ''");
            for (Map<String, Object> r : rows) {
                String val = Objects.toString(r.get("setting_value"), "").trim();
                if (!val.isBlank()) phones.add(val);
            }
        } catch (Exception ignored) {}
        try {
            List<Map<String, Object>> comp = jdbc.queryForList("SELECT COALESCE(phone, '') AS phone FROM company_profile WHERE TRIM(COALESCE(phone, '')) <> '' LIMIT 1");
            if (!comp.isEmpty()) {
                String val = Objects.toString(comp.getFirst().get("phone"), "").trim();
                if (!val.isBlank()) phones.add(val);
            }
        } catch (Exception ignored) {}
        return List.copyOf(phones);
    }

    private void dispatchEmailAlerts(
            EnquiryDtos.EnquirySubmittedEvent e,
            List<AdminRecipient> admins,
            CompanySettingsInfo company,
            Map<String, String> tokens) {
        EmailOutboxService outbox = emailOutboxProvider == null ? null : emailOutboxProvider.getIfAvailable();
        if (outbox == null) return;

        ServerNotificationTemplateService.RenderedEmail adminRendered = renderAdminEmail(e, company, tokens);
        Set<String> sentEmails = new LinkedHashSet<>();
        for (AdminRecipient admin : admins) {
            String email = safe(admin.email());
            if (email.isBlank() || !email.contains("@") || !sentEmails.add(email.toLowerCase(Locale.ROOT))) continue;
            try {
                outbox.sendWithOutbox(new EmailOutboxService.OutboxSendRequest(
                        email, null, null, adminRendered.subject(), adminRendered.body(), List.of(), null, null, null,
                        "ENQUIRY", e.enquiryId(), e.enquiryNo(), "PUBLIC_ENQUIRY_ADMIN_ALERT"));
            } catch (Exception ex) {
                log.warn("Admin email alert queued/failed for {} ({}): {}", email, e.enquiryNo(), ex.getMessage());
            }
        }

        if (isClientAckEnabled() && !safe(e.email()).isBlank() && e.email().contains("@")) {
            try {
                SmtpMailService.Attachment sigImage = loadSignatureImageAttachment();
                boolean isFeedback = isFeedbackSubmission(e);
                ServerNotificationTemplateService.RenderedEmail ackRendered =
                        renderClientAckEmail(e, company, tokens, sigImage != null);
                String ackTemplateKey = isFeedback ? "feedback_client_ack" : "PUBLIC_ENQUIRY_CLIENT_ACK";
                outbox.sendWithOutbox(new EmailOutboxService.OutboxSendRequest(
                        e.email().trim(), null, null, ackRendered.subject(), ackRendered.body(), List.of(), sigImage, null, null,
                        "ENQUIRY", e.enquiryId(), e.enquiryNo(), ackTemplateKey));
            } catch (Exception ex) {
                log.warn("Visitor confirmation email failed for {} ({}): {}", e.email(), e.enquiryNo(), ex.getMessage());
            }
        }
    }

    ServerNotificationTemplateService.RenderedEmail renderAdminEmail(
            EnquiryDtos.EnquirySubmittedEvent e,
            CompanySettingsInfo company,
            Map<String, String> tokens) {
        String kind = "FEEDBACK".equalsIgnoreCase(e.enquiryType()) ? "Client Feedback" : "Website Quote / Contact Enquiry";
        List<TokenTemplateEngine.MetaColumn> meta = new ArrayList<>();
        meta.add(new TokenTemplateEngine.MetaColumn("Reference No", e.enquiryNo()));
        meta.add(new TokenTemplateEngine.MetaColumn("Client", safe(e.fullName()).isBlank() ? "-" : safe(e.fullName())));
        meta.add(new TokenTemplateEngine.MetaColumn("Product / Source", firstNonBlank(e.productSeries(), firstNonBlank(e.sourcePage(), "Website"))));
        String mobileUrl = safe(tokens.get("MobileViewUrl"));
        if (!mobileUrl.isBlank()) {
            meta.add(new TokenTemplateEngine.MetaColumn("Mobile Quick-View", mobileUrl));
        }

        String footerMeta = firstNonBlank(company.contactLine(), firstNonBlank(company.email(), ""));
        var richStyle = new ServerNotificationTemplateService.RichCardStyle(
                "#0f766e",
                "#0e7490",
                kind,
                company.name(),
                "#0f766e",
                kind + " • " + e.enquiryNo(),
                firstNonBlank(e.companyName(), "Desktop Action Required in Website Enquiries"),
                kind + " " + e.enquiryNo() + " received from " + safe(e.fullName()),
                meta,
                List.of(),
                List.of(),
                "Review and convert to Quotation inside " + company.name() + " ERP Desktop",
                footerMeta
        );
        return templateService.renderRichEmail("enquiry_admin_alert", tokens, richStyle);
    }

    ServerNotificationTemplateService.RenderedEmail renderClientAckEmail(
            EnquiryDtos.EnquirySubmittedEvent e,
            CompanySettingsInfo company,
            Map<String, String> tokens) {
        return renderClientAckEmail(e, company, tokens, false);
    }

    ServerNotificationTemplateService.RenderedEmail renderClientAckEmail(
            EnquiryDtos.EnquirySubmittedEvent e,
            CompanySettingsInfo company,
            Map<String, String> tokens,
            boolean hasSignatureImage) {
        boolean isFeedback = isFeedbackSubmission(e);
        List<TokenTemplateEngine.MetaColumn> meta = new ArrayList<>();
        meta.add(new TokenTemplateEngine.MetaColumn("Reference No", e.enquiryNo()));
        if (isFeedback) {
            meta.add(new TokenTemplateEngine.MetaColumn("Rating Submitted", e.rating() != null ? e.rating() + " / 5" : "5 / 5"));
        } else {
            meta.add(new TokenTemplateEngine.MetaColumn("Product Interest", firstNonBlank(e.productSeries(), "General Inquiry")));
        }
        if (!safe(e.companyName()).isBlank()) {
            meta.add(new TokenTemplateEngine.MetaColumn("Organization", safe(e.companyName())));
        }

        List<String> sectionBlocks = new ArrayList<>();
        if (hasSignatureImage) {
            sectionBlocks.add("<div style=\"margin:10px 0 6px 0;\">" +
                    "<img src=\"cid:signatureImage\" alt=\"Authorized Signature\" " +
                    "style=\"width:auto; max-width:100%; max-height:115px; height:auto; display:block; border:none;\" /></div>");
        }

        String templateKey = isFeedback ? "feedback_client_ack" : "enquiry_client_ack";
        String kicker = isFeedback ? "Feedback Acknowledgement" : "Enquiry Acknowledgement";
        String title = isFeedback
                ? company.name() + " — Thank You for Your Feedback"
                : company.name() + " — Enquiry Acknowledgement";
        String preheader = isFeedback
                ? "Thank you for sharing your feedback with " + company.name() + " (Ref: " + e.enquiryNo() + ")"
                : "Thank you for contacting " + company.name() + " (Ref: " + e.enquiryNo() + ")";
        String footerMeta = firstNonBlank(company.contactLine(), firstNonBlank(company.email(), ""));

        var richStyle = new ServerNotificationTemplateService.RichCardStyle(
                "#0f766e",
                "#0e7490",
                kicker,
                company.name(),
                "#0f766e",
                title,
                "Reference " + e.enquiryNo(),
                preheader,
                meta,
                sectionBlocks,
                List.of(),
                company.name(),
                footerMeta
        );
        return templateService.renderRichEmail(templateKey, tokens, richStyle);
    }

    Map<String, String> buildTemplateTokens(EnquiryDtos.EnquirySubmittedEvent e, CompanySettingsInfo company) {
        boolean isFeedback = isFeedbackSubmission(e);
        String kind = isFeedback ? "Client Feedback" : "Website Quote / Contact Enquiry";
        String specs = joinNonBlank(" | ", e.npsSize(), e.pressureClass(), e.bodyMaterial(),
                safe(e.quantityText()).isBlank() ? "" : "Qty: " + safe(e.quantityText()));

        Map<String, String> tokens = new LinkedHashMap<>();
        tokens.put("CompanyName", company.name());
        tokens.put("AppName", company.name() + " ERP");
        tokens.put("CompanyAddress", company.address());
        tokens.put("CompanyPhone", company.phone());
        tokens.put("CompanyEmail", company.email());
        tokens.put("CompanyWebsite", company.website());
        tokens.put("CompanyContactLine", company.contactLine());
        tokens.put("SupportEmail", company.email());
        tokens.put("Signature", company.signature());

        tokens.put("EnquiryNo", safe(e.enquiryNo()));
        tokens.put("FeedbackNo", safe(e.enquiryNo()));
        tokens.put("EnquiryType", kind);
        tokens.put("ClientName", safe(e.fullName()).isBlank() ? "Valued Partner" : safe(e.fullName()));
        tokens.put("ClientCompany", firstNonBlank(e.companyName(), "-"));
        tokens.put("Phone", firstNonBlank(e.phone(), "-"));
        tokens.put("Email", firstNonBlank(e.email(), "-"));
        tokens.put("Location", firstNonBlank(e.cityState(), "-"));
        tokens.put("ProductSeries", firstNonBlank(e.productSeries(), "General Inquiry"));
        tokens.put("TechSpecs", specs.isBlank() ? "-" : specs);
        tokens.put("Rating", e.rating() != null ? e.rating() + " / 5" : "-");
        tokens.put("Message", safe(e.message()).isBlank() ? "(No detailed message provided)" : safe(e.message()));
        tokens.put("SourcePage", firstNonBlank(e.sourcePage(), "website"));
        String mobileUrl = safe(e.mobileViewToken()).isBlank() ? "" : buildMobileViewUrl(e.enquiryId(), e.mobileViewToken());
        tokens.put("MobileViewUrl", mobileUrl);
        return tokens;
    }

    CompanySettingsInfo loadCompanySettingsInfo() {
        String name = templateService.companyName();
        String address = setting("company.address", "");
        String phone = setting("company.phone", "");
        String email = firstNonBlank(setting("company.email", ""), templateService.companySupportEmail());
        String website = setting("company.website", "");
        String signature = firstNonBlank(
                setting("email.signature", ""),
                firstNonBlank(setting("signature.text", ""), "Regards,\n" + name));

        if (jdbc != null && (address.isBlank() || phone.isBlank() || email.isBlank() || "Your Organization".equals(name))) {
            try {
                List<Map<String, Object>> rows = jdbc.queryForList(
                        "SELECT COALESCE(name, '') AS name, COALESCE(address, '') AS address, COALESCE(phone, '') AS phone, COALESCE(email, '') AS email FROM company_profile LIMIT 1");
                if (!rows.isEmpty()) {
                    Map<String, Object> cp = rows.getFirst();
                    if ("Your Organization".equals(name)) {
                        name = firstNonBlank(Objects.toString(cp.get("name"), ""), name);
                    }
                    address = firstNonBlank(address, Objects.toString(cp.get("address"), ""));
                    phone = firstNonBlank(phone, Objects.toString(cp.get("phone"), ""));
                    email = firstNonBlank(email, Objects.toString(cp.get("email"), ""));
                }
            } catch (Exception ignored) {}
        }

        String contactLine = joinNonBlank(" • ", address, phone, email, website);
        return new CompanySettingsInfo(name, address, phone, email, website, contactLine, signature);
    }

    private String setting(String key, String fallback) {
        return templateService.setting(key, fallback);
    }

    private List<AdminRecipient> loadActiveAdminRecipients() {
        if (jdbc == null) return List.of();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, username, COALESCE(full_name, username) AS display_name, COALESCE(email, '') AS email, COALESCE(phone, '') AS phone " +
                "FROM users WHERE active = 1 AND UPPER(COALESCE(role, '')) IN ('ADMIN', 'SUPER_ADMIN', 'SUPERADMIN') ORDER BY id ASC");
        return rows.stream().map(r -> new AdminRecipient(
                ((Number) r.get("id")).intValue(),
                Objects.toString(r.get("username"), ""),
                Objects.toString(r.get("display_name"), ""),
                Objects.toString(r.get("email"), "").trim(),
                Objects.toString(r.get("phone"), "").trim()
        )).toList();
    }

    private boolean isClientAckEnabled() {
        return isBooleanSettingEnabled("enquiry.client_ack_email.enabled");
    }

    private boolean isClientAckWhatsappEnabled() {
        return isBooleanSettingEnabled("enquiry.client_ack_whatsapp.enabled");
    }

    SmtpMailService.Attachment loadSignatureImageAttachment() {
        if (!isBooleanSettingEnabled("email.signature.attachToEmail")) {
            return null;
        }
        String sigRef = setting("email.signature.image", "");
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
                        String fileName = firstNonBlank(Objects.toString(rows.getFirst().get("file_name"), ""), "signature.png");
                        String contentType = firstNonBlank(Objects.toString(rows.getFirst().get("content_type"), ""), "image/png");
                        return new SmtpMailService.Attachment(fileName, contentType, bytes);
                    }
                }
                return null;
            }
            Path p = Path.of(sigRef);
            if (Files.isRegularFile(p) && Files.isReadable(p)) {
                byte[] bytes = Files.readAllBytes(p);
                if (bytes.length > 0) {
                    String fileName = p.getFileName().toString();
                    String lower = fileName.toLowerCase(Locale.ROOT);
                    String contentType = (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) ? "image/jpeg" : "image/png";
                    return new SmtpMailService.Attachment(fileName, contentType, bytes);
                }
            }
        } catch (Exception ex) {
            log.warn("Could not resolve configured signature image ({}): {}", sigRef, ex.getMessage());
        }
        return null;
    }

    private static boolean isFeedbackSubmission(EnquiryDtos.EnquirySubmittedEvent e) {
        return e != null && "FEEDBACK".equalsIgnoreCase(safe(e.enquiryType()));
    }

    private boolean isBooleanSettingEnabled(String key) {
        if (jdbc == null) return true;
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT setting_value FROM application_setting WHERE setting_key=?", key);
            if (!rows.isEmpty() && rows.getFirst().get("setting_value") != null) {
                return !"false".equalsIgnoreCase(rows.getFirst().get("setting_value").toString().trim());
            }
        } catch (Exception ignored) {}
        return true;
    }

    String buildMobileViewUrl(long enquiryId, String token) {
        String base = switch (deploymentEnvironment) {
            case "PROD", "PRODUCTION" -> publicUrlProd;
            case "UAT", "STAGING" -> publicUrlUat;
            default -> publicUrlLocal;
        };
        return base + "/api/public/enquiry-view?id=" + enquiryId + "&token=" + token;
    }

    private static String firstNonBlank(String primary, String fallback) {
        return safe(primary).isBlank() ? safe(fallback) : safe(primary);
    }

    private static String joinNonBlank(String sep, String... items) {
        StringBuilder sb = new StringBuilder();
        for (String s : items) {
            if (s == null || s.isBlank()) continue;
            if (!sb.isEmpty()) sb.append(sep);
            sb.append(s.trim());
        }
        return sb.toString();
    }

    private static String cleanUrl(String url, String fallback) {
        String val = (url == null || url.isBlank()) ? fallback : url.trim();
        return val.replaceAll("/+$", "");
    }

    private static String normalizeDigits(String phone) {
        return phone.replaceAll("[^0-9]", "");
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }

    record CompanySettingsInfo(
            String name,
            String address,
            String phone,
            String email,
            String website,
            String contactLine,
            String signature
    ) {}

    private record AdminRecipient(int id, String username, String displayName, String email, String phone) {}
}

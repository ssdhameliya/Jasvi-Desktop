package org.example.server.auth;

import org.example.server.communication.EmailOutboxService;
import org.example.server.communication.ServerNotificationTemplateService;
import org.example.server.licensing.ClientRegistryService;
import org.example.server.persistence.JpaNativeRepository;
import org.example.server.util.BusinessClock;
import org.example.server.whatsapp.BusinessWhatsappService;
import org.example.server.whatsapp.WahaDtos;
import org.example.shared.communication.TokenTemplateEngine.ActionButton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * Issues single-use registration approval action tokens and dispatches Admin approval alerts
 * and End-User decision notifications strictly outside database transaction locks.
 */
@Service
public class RegistrationApprovalNotificationService {
    private static final Logger log = LoggerFactory.getLogger(RegistrationApprovalNotificationService.class);

    public static final String KEY_NOTIFY_ADMIN_EMAIL = "registration.approval.notifyAdminEmail";
    public static final String KEY_NOTIFY_ADMIN_WHATSAPP = "registration.approval.notifyAdminWhatsapp";
    public static final String KEY_NOTIFY_USER_EMAIL = "registration.decision.notifyUserEmail";
    public static final String KEY_NOTIFY_USER_WHATSAPP = "registration.decision.notifyUserWhatsapp";
    public static final long ACTION_TTL_HOURS = 72L;

    public record UserDecisionEvent(
            long registrationId,
            boolean approved,
            String fullName,
            String username,
            String email,
            String phone,
            String requestedRole,
            String assignedRole,
            String mfaRequirement,
            String reviewedBy,
            String rejectionReason,
            String channel,
            String companyName,
            String companyCode
    ) {
        public UserDecisionEvent(
                long registrationId,
                boolean approved,
                String fullName,
                String username,
                String email,
                String phone,
                String requestedRole,
                String assignedRole,
                String mfaRequirement,
                String reviewedBy,
                String rejectionReason
        ) {
            this(registrationId, approved, fullName, username, email, phone, requestedRole, assignedRole,
                    mfaRequirement, reviewedBy, rejectionReason, "ADMIN_REVIEW", null, null);
        }
        public UserDecisionEvent(
                long registrationId,
                boolean approved,
                String fullName,
                String username,
                String email,
                String phone,
                String requestedRole,
                String assignedRole,
                String mfaRequirement,
                String reviewedBy,
                String rejectionReason,
                String channel
        ) {
            this(registrationId, approved, fullName, username, email, phone, requestedRole, assignedRole,
                    mfaRequirement, reviewedBy, rejectionReason, channel, null, null);
        }
    }

    record AdminRecipient(int id, String name, String email, String phone, String companyName, String companyCode) {
        boolean isCompanyScoped() {
            return !companyName.isBlank() || !companyCode.isBlank();
        }
        boolean matchesCompany(String targetName, String targetCode) {
            if (targetCode != null && !targetCode.isBlank() && !companyCode.isBlank()
                    && companyCode.equalsIgnoreCase(targetCode.trim())) {
                return true;
            }
            if (targetName != null && !targetName.isBlank() && !companyName.isBlank()
                    && companyName.equalsIgnoreCase(targetName.trim())) {
                return true;
            }
            return false;
        }
    }

    private record AdminDispatchTarget(String email, String phone, String reviewUrl) {}

    private final JpaNativeRepository jdbc;
    private final EmailOutboxService emailOutboxService;
    private final SmtpMailService smtpMailService;
    private final BusinessWhatsappService whatsappService;
    private final ClientRegistryService clientRegistryService;
    private final Executor dispatchExecutor;
    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    public RegistrationApprovalNotificationService(
            JpaNativeRepository jdbc,
            @Autowired(required = false) EmailOutboxService emailOutboxService,
            @Autowired(required = false) SmtpMailService smtpMailService,
            @Autowired(required = false) BusinessWhatsappService whatsappService,
            @Autowired(required = false) ClientRegistryService clientRegistryService
    ) {
        this(jdbc, emailOutboxService, smtpMailService, whatsappService, clientRegistryService,
                task -> Thread.ofVirtual().start(task));
    }

    public RegistrationApprovalNotificationService(
            JpaNativeRepository jdbc,
            EmailOutboxService emailOutboxService,
            SmtpMailService smtpMailService,
            BusinessWhatsappService whatsappService,
            ClientRegistryService clientRegistryService,
            Executor dispatchExecutor
    ) {
        this.jdbc = jdbc;
        this.emailOutboxService = emailOutboxService;
        this.smtpMailService = smtpMailService;
        this.whatsappService = whatsappService;
        this.clientRegistryService = clientRegistryService;
        this.dispatchExecutor = dispatchExecutor != null ? dispatchExecutor : task -> Thread.ofVirtual().start(task);
    }

    public boolean isNotifyAdminEmailEnabled() {
        return readBooleanSetting(KEY_NOTIFY_ADMIN_EMAIL, true);
    }

    public boolean isNotifyAdminWhatsappEnabled() {
        return readBooleanSetting(KEY_NOTIFY_ADMIN_WHATSAPP, true);
    }

    public boolean isNotifyUserEmailEnabled() {
        return readBooleanSetting(KEY_NOTIFY_USER_EMAIL, true);
    }

    public boolean isNotifyUserWhatsappEnabled() {
        return readBooleanSetting(KEY_NOTIFY_USER_WHATSAPP, true);
    }

    /**
     * Persists a single-use approval action token per reachable active Company Admin inside the active
     * transaction and schedules post-commit Email & WhatsApp delivery according to Admin settings.
     *
     * @return {@code true} if at least one Admin Email or WhatsApp alert target was queued
     */
    public boolean issueTokensAndScheduleAdminAlerts(
            long registrationId,
            String fullName,
            String username,
            String email,
            String phone,
            String requestedRole
    ) {
        return issueTokensAndScheduleAdminAlerts(registrationId, fullName, username, email, phone, requestedRole, null, null);
    }

    public boolean issueTokensAndScheduleAdminAlerts(
            long registrationId,
            String fullName,
            String username,
            String email,
            String phone,
            String requestedRole,
            String companyName,
            String companyCode
    ) {
        boolean sendAdminEmail = isNotifyAdminEmailEnabled();
        boolean sendAdminWhatsapp = isNotifyAdminWhatsappEnabled();
        boolean sendUserEmail = isNotifyUserEmailEnabled() && email != null && !email.isBlank();
        boolean sendUserWhatsapp = isNotifyUserWhatsappEnabled() && phone != null && !phone.isBlank();

        List<AdminDispatchTarget> targets = new ArrayList<>();
        List<String> notifiedSummary = new ArrayList<>();
        if (sendAdminEmail || sendAdminWhatsapp) {
            List<AdminRecipient> admins = findActiveAdmins(companyName, companyCode);
            if (admins.isEmpty()) {
                log.warn("Registration {} for company '{}' entered PENDING_ADMIN_APPROVAL with no matching active Company Admin found",
                        registrationId, safe(companyName, "DEFAULT"));
            } else {
                String baseUrl = resolveBaseUrl();
                for (AdminRecipient admin : admins) {
                    boolean adminHasEmail = sendAdminEmail && !admin.email().isBlank();
                    boolean adminHasPhone = sendAdminWhatsapp && !admin.phone().isBlank();
                    if (!adminHasEmail && !adminHasPhone) {
                        continue;
                    }
                    String rawToken = generateRawToken();
                    String tokenHash = sha256Hex(rawToken);
                    jdbc.update("""
                            INSERT INTO registration_approval_action(registration_id, token_hash, recipient_user_id, expires_at)
                            VALUES (?, ?, ?, CURRENT_TIMESTAMP + INTERVAL '72 hours')
                            """, registrationId, tokenHash, admin.id());
                    String reviewUrl = baseUrl + "/api/auth/registration/review?token=" + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
                    targets.add(new AdminDispatchTarget(adminHasEmail ? admin.email() : "", adminHasPhone ? admin.phone() : "", reviewUrl));
                    String contact = !admin.email().isBlank() ? admin.email() : admin.phone();
                    notifiedSummary.add(admin.name() + (contact.isBlank() ? "" : " (" + contact + ")"));
                }
            }
        }
        String notifiedText = notifiedSummary.isEmpty()
                ? (safe(companyName, "").isBlank() ? "No matching active Admin notified" : "No Admin assigned for " + safe(companyName, ""))
                : String.join(", ", notifiedSummary);
        try {
            jdbc.update("UPDATE registration_request SET notified_admins = ? WHERE id = ?", notifiedText, registrationId);
        } catch (Exception ignored) {}

        if (targets.isEmpty() && !sendUserEmail && !sendUserWhatsapp) {
            return false;
        }

        String submittedAt = BusinessClock.formatTimestamp(BusinessClock.nowUtc());
        String safeFullName = safe(fullName, safe(username, "Applicant"));
        String safeUsername = safe(username, "");
        String safeEmail = safe(email, "");
        String safePhone = safe(phone, "");
        String safeRole = safe(requestedRole, "USER");

        afterCommitOrRun(() -> {
            if (!targets.isEmpty()) {
                dispatchAdminAlerts(
                        registrationId, safeFullName, safeUsername,
                        safeEmail.isBlank() ? "Not provided" : safeEmail,
                        safePhone.isBlank() ? "Not provided" : safePhone,
                        safeRole, submittedAt, targets);
            }
            if (sendUserEmail || sendUserWhatsapp) {
                dispatchUserSubmissionReceipt(
                        registrationId, safeFullName, safeUsername, safeEmail, safePhone,
                        safeRole, submittedAt, sendUserEmail, sendUserWhatsapp);
            }
        });
        return !targets.isEmpty();
    }

    /** Schedules post-commit approval or denial notifications back to the user and Company Admins. */
    public void scheduleUserDecisionNotification(UserDecisionEvent event) {
        if (event == null) return;
        boolean sendUserEmail = isNotifyUserEmailEnabled() && event.email() != null && !event.email().isBlank();
        boolean sendUserWhatsapp = isNotifyUserWhatsappEnabled() && event.phone() != null && !event.phone().isBlank();
        boolean sendAdminEmail = isNotifyAdminEmailEnabled();
        boolean sendAdminWhatsapp = isNotifyAdminWhatsappEnabled();
        List<AdminRecipient> admins = (sendAdminEmail || sendAdminWhatsapp)
                ? findActiveAdmins(event.companyName(), event.companyCode()) : List.of();
        if (!sendUserEmail && !sendUserWhatsapp && admins.isEmpty()) {
            return;
        }
        String reviewedAt = BusinessClock.formatTimestamp(BusinessClock.nowUtc());
        afterCommitOrRun(() -> {
            if (sendUserEmail || sendUserWhatsapp) {
                dispatchUserDecision(event, sendUserEmail, sendUserWhatsapp, reviewedAt);
            }
            if (!admins.isEmpty()) {
                dispatchAdminDecisionConfirmation(event, admins, sendAdminEmail, sendAdminWhatsapp, reviewedAt);
            }
        });
    }

    private void dispatchAdminAlerts(
            long registrationId,
            String fullName,
            String username,
            String email,
            String phone,
            String requestedRole,
            String submittedAt,
            List<AdminDispatchTarget> targets
    ) {
        ServerNotificationTemplateService templates = ServerNotificationTemplateService.forJdbc(jdbc);
        for (AdminDispatchTarget target : targets) {
            Map<String, String> tokens = new LinkedHashMap<>();
            tokens.put("FullName", fullName);
            tokens.put("Username", username);
            tokens.put("Email", email);
            tokens.put("Phone", phone);
            tokens.put("RequestedRole", requestedRole);
            tokens.put("ReviewUrl", target.reviewUrl());
            tokens.put("SubmittedAt", submittedAt);

            if (!target.email().isBlank()) {
                try {
                    var style = new ServerNotificationTemplateService.CardStyle(
                            "#1e3a8a", "#2563eb",
                            "USER APPROVAL REQUIRED",
                            "New Self-Registration Request: " + fullName,
                            List.of(new ActionButton("Open Online Approval Card", target.reviewUrl(), "#2563eb")),
                            "Single-use approval link expires in " + ACTION_TTL_HOURS + " hours."
                    );
                    var rendered = templates.renderEmail("registration_admin_approval_request", tokens, style, Set.of());
                    deliverEmail(
                            target.email(),
                            rendered.subject(),
                            rendered.body(),
                            "REGISTRATION_REQUEST",
                            registrationId,
                            String.valueOf(registrationId),
                            "registration_admin_approval_request"
                    );
                } catch (Exception ex) {
                    log.warn("Failed to dispatch registration admin approval email to {}: {}", target.email(), ex.getMessage());
                }
            }

            if (!target.phone().isBlank() && whatsappService != null) {
                try {
                    String waBody = templates.renderWhatsapp("registration_admin_approval_request", tokens);
                    whatsappService.sendText(new WahaDtos.TextSendRequest(target.phone(), waBody, null));
                } catch (Exception ex) {
                    log.warn("Failed to dispatch registration admin approval WhatsApp to {}: {}", target.phone(), ex.getMessage());
                }
            }
        }
    }

    private void dispatchUserSubmissionReceipt(
            long registrationId,
            String fullName,
            String username,
            String email,
            String phone,
            String requestedRole,
            String submittedAt,
            boolean sendEmail,
            boolean sendWhatsapp
    ) {
        ServerNotificationTemplateService templates = ServerNotificationTemplateService.forJdbc(jdbc);
        Map<String, String> tokens = new LinkedHashMap<>();
        tokens.put("FullName", fullName);
        tokens.put("Username", username);
        tokens.put("RequestedRole", requestedRole);
        tokens.put("SubmittedAt", submittedAt);

        if (sendEmail && !email.isBlank()) {
            try {
                var style = new ServerNotificationTemplateService.CardStyle(
                        "#0369a1", "#0284c7",
                        "REGISTRATION SUBMITTED",
                        "Awaiting Company Administrator Review",
                        List.of(),
                        "We will notify you by Email / WhatsApp as soon as your Administrator reviews your account."
                );
                var rendered = templates.renderEmail("registration_user_submitted", tokens, style, Set.of());
                deliverEmail(
                        email.trim(),
                        rendered.subject(),
                        rendered.body(),
                        "REGISTRATION_REQUEST",
                        registrationId,
                        String.valueOf(registrationId),
                        "registration_user_submitted"
                );
            } catch (Exception ex) {
                log.warn("Failed to dispatch user submission receipt email to {}: {}", email, ex.getMessage());
            }
        }

        if (sendWhatsapp && !phone.isBlank() && whatsappService != null) {
            try {
                String waBody = templates.renderWhatsapp("registration_user_submitted", tokens);
                whatsappService.sendText(new WahaDtos.TextSendRequest(phone.trim(), waBody, null));
            } catch (Exception ex) {
                log.warn("Failed to dispatch user submission receipt WhatsApp to {}: {}", phone, ex.getMessage());
            }
        }
    }

    private void dispatchAdminDecisionConfirmation(
            UserDecisionEvent event,
            List<AdminRecipient> admins,
            boolean sendEmail,
            boolean sendWhatsapp,
            String reviewedAt
    ) {
        ServerNotificationTemplateService templates = ServerNotificationTemplateService.forJdbc(jdbc);
        String decision = event.approved() ? "APPROVED" : "REJECTED";
        String roleText = event.approved()
                ? safe(event.assignedRole(), safe(event.requestedRole(), "USER"))
                : safe(event.requestedRole(), "USER");
        String channelText = safe(event.channel(), "ADMIN_REVIEW");
        Map<String, String> tokens = new LinkedHashMap<>();
        tokens.put("FullName", safe(event.fullName(), safe(event.username(), "Applicant")));
        tokens.put("Username", safe(event.username(), ""));
        tokens.put("Decision", decision);
        tokens.put("AssignedRole", roleText);
        tokens.put("RejectionReason", event.approved()
                ? "Account approved and activated"
                : safe(event.rejectionReason(), "No remarks specified"));
        tokens.put("ReviewedBy", safe(event.reviewedBy(), "Company Administrator"));
        tokens.put("ReviewedAt", reviewedAt);
        tokens.put("Channel", channelText);

        for (AdminRecipient admin : admins) {
            if (sendEmail && !admin.email().isBlank()) {
                try {
                    var style = event.approved()
                            ? new ServerNotificationTemplateService.CardStyle(
                                    "#166534", "#16a34a",
                                    "ACTION CONFIRMED",
                                    "User Account Approved (" + tokens.get("Username") + ")",
                                    List.of(),
                                    "Decision audit confirmation logged under User Management.")
                            : new ServerNotificationTemplateService.CardStyle(
                                    "#991b1b", "#dc2626",
                                    "ACTION CONFIRMED",
                                    "User Registration Declined (" + tokens.get("Username") + ")",
                                    List.of(),
                                    "Decision audit confirmation logged under Registration Approvals.");
                    var rendered = templates.renderEmail("registration_admin_action_confirmation", tokens, style, Set.of());
                    deliverEmail(
                            admin.email(),
                            rendered.subject(),
                            rendered.body(),
                            "REGISTRATION_REQUEST",
                            event.registrationId(),
                            String.valueOf(event.registrationId()),
                            "registration_admin_action_confirmation"
                    );
                } catch (Exception ex) {
                    log.warn("Failed to dispatch admin decision confirmation email to {}: {}", admin.email(), ex.getMessage());
                }
            }
            if (sendWhatsapp && !admin.phone().isBlank() && whatsappService != null) {
                try {
                    String waBody = templates.renderWhatsapp("registration_admin_action_confirmation", tokens);
                    whatsappService.sendText(new WahaDtos.TextSendRequest(admin.phone(), waBody, null));
                } catch (Exception ex) {
                    log.warn("Failed to dispatch admin decision confirmation WhatsApp to {}: {}", admin.phone(), ex.getMessage());
                }
            }
        }
    }

    private void dispatchUserDecision(
            UserDecisionEvent event,
            boolean sendEmail,
            boolean sendWhatsapp,
            String reviewedAt
    ) {
        ServerNotificationTemplateService templates = ServerNotificationTemplateService.forJdbc(jdbc);
        String templateKey = event.approved() ? "registration_user_approved" : "registration_user_rejected";

        Map<String, String> tokens = new LinkedHashMap<>();
        tokens.put("FullName", safe(event.fullName(), safe(event.username(), "User")));
        tokens.put("Username", safe(event.username(), ""));
        tokens.put("RequestedRole", safe(event.requestedRole(), "USER"));
        tokens.put("AssignedRole", safe(event.assignedRole(), safe(event.requestedRole(), "USER")));
        tokens.put("MfaRequirement", safe(event.mfaRequirement(), "Password + Authenticator MFA"));
        tokens.put("ReviewedBy", safe(event.reviewedBy(), "Company Administrator"));
        tokens.put("ReviewedAt", reviewedAt);
        tokens.put("RejectionReason", safe(event.rejectionReason(), "No remarks specified"));

        if (sendEmail) {
            try {
                var style = event.approved()
                        ? new ServerNotificationTemplateService.CardStyle(
                                "#166534", "#16a34a",
                                "ACCOUNT APPROVED",
                                "Welcome to " + templates.companyName() + " ERP",
                                List.of(),
                                "You can now sign in with your registered username.")
                        : new ServerNotificationTemplateService.CardStyle(
                                "#991b1b", "#dc2626",
                                "REGISTRATION DECISION",
                                "Registration Request Not Approved",
                                List.of(),
                                "Contact your company administrator for further assistance.");
                var rendered = templates.renderEmail(templateKey, tokens, style, Set.of());
                deliverEmail(
                        event.email().trim(),
                        rendered.subject(),
                        rendered.body(),
                        "REGISTRATION_REQUEST",
                        event.registrationId(),
                        String.valueOf(event.registrationId()),
                        templateKey
                );
            } catch (Exception ex) {
                log.warn("Failed to dispatch user decision email to {}: {}", event.email(), ex.getMessage());
            }
        }

        if (sendWhatsapp && whatsappService != null) {
            try {
                String waBody = templates.renderWhatsapp(templateKey, tokens);
                whatsappService.sendText(new WahaDtos.TextSendRequest(event.phone().trim(), waBody, null));
            } catch (Exception ex) {
                log.warn("Failed to dispatch user decision WhatsApp to {}: {}", event.phone(), ex.getMessage());
            }
        }
    }

    private void deliverEmail(
            String to,
            String subject,
            String body,
            String entityType,
            long entityId,
            String referenceNo,
            String templateKey
    ) {
        if (emailOutboxService != null) {
            emailOutboxService.sendWithOutbox(new EmailOutboxService.OutboxSendRequest(
                    to, null, null, subject, body, List.of(), null, null, null,
                    entityType, entityId, referenceNo, templateKey
            ));
        } else if (smtpMailService != null) {
            smtpMailService.sendBusiness(to, subject, body);
        }
    }

    private List<AdminRecipient> findActiveAdmins() {
        return findActiveAdmins(null, null);
    }

    List<AdminRecipient> findActiveAdmins(String companyName, String companyCode) {
        List<AdminRecipient> all = jdbc.query("""
                SELECT id,
                       COALESCE(NULLIF(TRIM(full_name), ''), username) AS admin_name,
                       COALESCE(email, '') AS email,
                       COALESCE(phone, '') AS phone,
                       COALESCE(company_name, '') AS company_name,
                       COALESCE(company_code, '') AS company_code
                  FROM users
                 WHERE UPPER(TRIM(COALESCE(role, ''))) = 'ADMIN'
                   AND COALESCE(active, 1) <> 0
                   AND COALESCE(locked, 0) = 0
                   AND UPPER(TRIM(COALESCE(approval_status, 'APPROVED'))) = 'APPROVED'
                 ORDER BY id
                """, (row, idx) -> new AdminRecipient(
                row.getInt(1),
                safe(row.getString(2), "Company Admin"),
                safe(row.getString(3), ""),
                safe(row.getString(4), ""),
                safe(row.getString(5), ""),
                safe(row.getString(6), "")
        ));
        boolean hasTargetCompany = (companyName != null && !companyName.isBlank()) || (companyCode != null && !companyCode.isBlank());
        if (!hasTargetCompany) {
            return all;
        }
        List<AdminRecipient> exactMatches = all.stream()
                .filter(a -> a.matchesCompany(companyName, companyCode))
                .toList();
        if (!exactMatches.isEmpty()) {
            return exactMatches;
        }
        // Fallback only to un-scoped/global admins so Company B's assigned Admin never receives Company A's request.
        return all.stream()
                .filter(a -> !a.isCompanyScoped())
                .toList();
    }

    private boolean readBooleanSetting(String key, boolean fallback) {
        try {
            List<String> rows = jdbc.query(
                    "SELECT setting_value FROM application_setting WHERE setting_key = ?",
                    (row, idx) -> row.getString(1),
                    key
            );
            if (rows.isEmpty() || rows.getFirst() == null || rows.getFirst().isBlank()) {
                return fallback;
            }
            String norm = rows.getFirst().trim().toLowerCase(Locale.ROOT);
            if ("false".equals(norm) || "0".equals(norm) || "no".equals(norm) || "off".equals(norm)) {
                return false;
            }
            if ("true".equals(norm) || "1".equals(norm) || "yes".equals(norm) || "on".equals(norm)) {
                return true;
            }
            return fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private String resolveBaseUrl() {
        String raw = clientRegistryService != null ? clientRegistryService.resolveEffectiveServerPublicUrl() : "";
        if (raw == null || raw.isBlank()) {
            return "http://localhost:58080";
        }
        String trimmed = raw.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private void afterCommitOrRun(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatchExecutor.execute(task);
                }
            });
        } else {
            dispatchExecutor.execute(task);
        }
    }

    private String generateRawToken() {
        byte[] buf = new byte[32];
        secureRandom.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    public static String sha256Hex(String rawToken) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((rawToken == null ? "" : rawToken).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String safe(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}

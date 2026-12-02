package org.example.server.auth;

import org.example.server.admin.AdminService;
import org.example.server.communication.ServerNotificationTemplateService;
import org.example.server.licensing.LicenseVerifierService;
import org.example.server.master.RoleMasterService;
import org.example.server.persistence.JpaNativeRepository;
import org.example.server.util.BusinessClock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.web.util.HtmlUtils;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Handles bot-safe online review rendering (GET) and explicit Admin activation/rejection
 * confirmation (POST) for self-registered user accounts via single-use hashed tokens.
 */
@Service
public class RegistrationApprovalLinkService {

    public record WebHtmlResult(int statusCode, String html) {}

    private record ActionRow(
            long actionId,
            long registrationId,
            Integer recipientUserId,
            boolean expired,
            boolean used,
            String usedAction,
            String actedByName,
            String actedChannel,
            String fullName,
            String username,
            String email,
            String phone,
            String requestedRole,
            String status,
            String requestedAt,
            String recipientName
    ) {}

    private final JpaNativeRepository jdbc;
    private final AdminService adminService;
    private final RoleMasterService roleMaster;
    private final LicenseVerifierService licenseVerifier;

    @Autowired
    public RegistrationApprovalLinkService(
            JpaNativeRepository jdbc,
            AdminService adminService,
            RoleMasterService roleMaster,
            @Autowired(required = false) LicenseVerifierService licenseVerifier
    ) {
        this.jdbc = jdbc;
        this.adminService = adminService;
        this.roleMaster = roleMaster;
        this.licenseVerifier = licenseVerifier;
    }

    /** Renders read-only HTML approval review form without consuming the single-use token. */
    @Transactional(readOnly = true)
    public WebHtmlResult loadReviewPage(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return new WebHtmlResult(400, renderStatusHtml(
                    "#b91c1c", "Invalid Link", "Approval Link Missing Token",
                    "This online registration approval link is incomplete. Please open the full link from your Email or WhatsApp notification, or review inside Administration → Registration Approvals."));
        }
        ActionRow row = findActionByToken(rawToken, false);
        if (row == null) {
            return new WebHtmlResult(400, renderStatusHtml(
                    "#b91c1c", "Invalid Link", "Unrecognized Approval Link",
                    "This registration approval token does not match any active request. Review pending users inside Administration → Registration Approvals."));
        }
        if (row.used() || !"PENDING_ADMIN_APPROVAL".equalsIgnoreCase(row.status())) {
            return new WebHtmlResult(200, renderAlreadyProcessedHtml(row));
        }
        if (row.expired()) {
            return new WebHtmlResult(410, renderStatusHtml(
                    "#b45309", "Link Expired", "Approval Link Has Expired",
                    "For security, online approval links expire after 72 hours. Please sign in to Jasvi ERP → Administration → Registration Approvals to review " + row.username() + "."));
        }

        List<RoleMasterService.RoleDefinition> assignableRoles = roleMaster.activeRoles().stream()
                .filter(r -> !"ADMIN".equalsIgnoreCase(r.code()) && !"SUPER_ADMIN".equalsIgnoreCase(r.code()))
                .toList();
        return new WebHtmlResult(200, renderReviewFormHtml(rawToken, row, assignableRoles));
    }

    /** Atomically executes Admin approval or denial after explicit form submission. */
    @Transactional
    public WebHtmlResult confirmDecision(String rawToken, String decision, String selectedRole, String reason) {
        if (rawToken == null || rawToken.isBlank()) {
            return new WebHtmlResult(400, renderStatusHtml(
                    "#b91c1c", "Invalid Request", "Missing Security Token",
                    "Cannot process decision without a valid single-use approval token."));
        }
        String action = decision == null ? "" : decision.trim().toUpperCase(Locale.ROOT);
        if (!"APPROVE".equals(action) && !"REJECT".equals(action)) {
            return new WebHtmlResult(400, renderStatusHtml(
                    "#b91c1c", "Invalid Action", "Unsupported Decision Action",
                    "Please choose either Approve & Activate User or Deny Request from the review page."));
        }

        ActionRow row = findActionByToken(rawToken, true);
        if (row == null) {
            return new WebHtmlResult(400, renderStatusHtml(
                    "#b91c1c", "Invalid Link", "Unrecognized Approval Link",
                    "This registration approval link could not be verified."));
        }
        if (row.used() || !"PENDING_ADMIN_APPROVAL".equalsIgnoreCase(row.status())) {
            return new WebHtmlResult(200, renderAlreadyProcessedHtml(row));
        }
        if (row.expired()) {
            return new WebHtmlResult(410, renderStatusHtml(
                    "#b45309", "Link Expired", "Approval Link Has Expired",
                    "This 72-hour online approval link has expired. Please review this request from Jasvi ERP Desktop."));
        }

        if ("APPROVE".equals(action) && licenseVerifier != null) {
            var license = licenseVerifier.checkLicense();
            if (!license.isWriteAllowed()) {
                String statusName = license.status() != null ? license.status().name() : "UNLICENSED";
                return new WebHtmlResult(403, renderStatusHtml(
                        "#b45309", "License Required", "Active Company License Required",
                        "Workspace license status is " + statusName
                                + ". Activate or sync a valid subscription before approving new ERP users."));
            }
        }

        String resolvedActor = safe(row.recipientName(), "Company Admin");
        try {
            jdbc.update("""
                    UPDATE registration_approval_action
                       SET used_at = CURRENT_TIMESTAMP,
                           used_action = ?,
                           acted_by_user_id = COALESCE(recipient_user_id, ?),
                           acted_by_name = ?,
                           acted_channel = 'ONLINE_LINK'
                     WHERE id = ?
                    """, action, row.recipientUserId(), resolvedActor, row.actionId());

            if ("APPROVE".equals(action)) {
                String assignedRole = (selectedRole == null || selectedRole.isBlank())
                        ? row.requestedRole()
                        : selectedRole.trim();
                var result = adminService.approveRegistrationFromLink(
                        row.registrationId(), assignedRole, row.recipientUserId(), resolvedActor);
                return new WebHtmlResult(200, renderStatusHtml(
                        "#15803d", "User Activated",
                        "Approved: " + row.fullName() + " (" + row.username() + ")",
                        result.message() + " Confirmation notification has been queued according to Admin notification settings."));
            }

            var result = adminService.rejectRegistrationFromLink(
                    row.registrationId(), reason, row.recipientUserId(), resolvedActor);
            return new WebHtmlResult(200, renderStatusHtml(
                    "#b91c1c", "Request Denied",
                    "Denied: " + row.fullName() + " (" + row.username() + ")",
                    result.message() + ". End-user notification has been queued according to Admin notification settings."));
        } catch (IllegalArgumentException | IllegalStateException | SecurityException ex) {
            markRollbackIfActive();
            return new WebHtmlResult(400, renderStatusHtml(
                    "#b91c1c", "Cannot Complete Request", "Approval Action Blocked",
                    safe(ex.getMessage(), "Unable to process this registration decision.")));
        }
    }

    private ActionRow findActionByToken(String rawToken, boolean lockForUpdate) {
        String tokenHash = RegistrationApprovalNotificationService.sha256Hex(rawToken.trim());
        String lockClause = lockForUpdate ? " FOR UPDATE OF a, r" : "";
        List<ActionRow> rows = jdbc.query("""
                SELECT a.id,
                       a.registration_id,
                       a.recipient_user_id,
                       CASE WHEN a.expires_at < CURRENT_TIMESTAMP THEN 1 ELSE 0 END,
                       CASE WHEN a.used_at IS NOT NULL THEN 1 ELSE 0 END,
                       COALESCE(a.used_action, ''),
                       COALESCE(a.acted_by_name, ''),
                       COALESCE(a.acted_channel, ''),
                       COALESCE(r.full_name, r.username),
                       r.username,
                       COALESCE(r.email, ''),
                       COALESCE(r.phone, ''),
                       COALESCE(r.requested_role, ''),
                       r.status,
                       COALESCE(CAST(r.requested_at AS TEXT), ''),
                       COALESCE(NULLIF(TRIM(u.full_name), ''), u.username, 'Company Admin')
                  FROM registration_approval_action a
                  JOIN registration_request r ON r.id = a.registration_id
                  LEFT JOIN users u ON u.id = a.recipient_user_id
                 WHERE a.token_hash = ?
                """ + lockClause, (row, idx) -> new ActionRow(
                row.getLong(1),
                row.getLong(2),
                row.getObject(3) instanceof Number n ? n.intValue() : null,
                row.getInt(4) == 1,
                row.getInt(5) == 1,
                safe(row.getString(6), ""),
                safe(row.getString(7), ""),
                safe(row.getString(8), ""),
                safe(row.getString(9), ""),
                safe(row.getString(10), ""),
                safe(row.getString(11), ""),
                safe(row.getString(12), ""),
                safe(row.getString(13), ""),
                safe(row.getString(14), ""),
                safe(row.getString(15), ""),
                safe(row.getString(16), "Company Admin")
        ), tokenHash);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private String renderAlreadyProcessedHtml(ActionRow row) {
        String finalStatus = switch (row.status().toUpperCase(Locale.ROOT)) {
            case "APPROVED" -> "APPROVED";
            case "REJECTED" -> "REJECTED";
            default -> safe(row.usedAction(), safe(row.status(), "PROCESSED"));
        };
        String accent = "APPROVED".equals(finalStatus) ? "#15803d" : "#b45309";
        String by = safe(row.actedByName(), "Administrator");
        String channelLabel = switch (row.actedChannel()) {
            case "DESKTOP_APP" -> "Jasvi ERP Desktop App";
            case "ONLINE_LINK" -> "Online Email/WhatsApp Link";
            default -> "Administrator Review";
        };
        return renderStatusHtml(
                accent,
                "Already " + finalStatus,
                "Request Already Processed (" + row.username() + ")",
                "This self-registration request for " + row.fullName() + " has already been marked "
                        + finalStatus + " by " + by + " via " + channelLabel + ". No further action is required.");
    }

    private String renderReviewFormHtml(
            String rawToken,
            ActionRow row,
            List<RoleMasterService.RoleDefinition> assignableRoles
    ) {
        String companyName = ServerNotificationTemplateService.forJdbc(jdbc).companyName();
        StringBuilder roleOptions = new StringBuilder();
        String requestedNorm = safe(row.requestedRole(), "");
        boolean matchedRequested = false;
        for (RoleMasterService.RoleDefinition role : assignableRoles) {
            boolean selected = role.code().equalsIgnoreCase(requestedNorm) || role.displayName().equalsIgnoreCase(requestedNorm);
            if (selected) matchedRequested = true;
            roleOptions.append("<option value=\"")
                    .append(esc(role.code()))
                    .append("\"")
                    .append(selected ? " selected" : "")
                    .append(">")
                    .append(esc(role.displayName()))
                    .append(" (").append(esc(role.code())).append(")")
                    .append("</option>");
        }
        if (!matchedRequested && !requestedNorm.isBlank()
                && !"ADMIN".equalsIgnoreCase(requestedNorm) && !"SUPER_ADMIN".equalsIgnoreCase(requestedNorm)) {
            roleOptions.insert(0, "<option value=\"" + esc(requestedNorm) + "\" selected>" + esc(requestedNorm) + "</option>");
        }

        Instant submittedInstant = toInstant(row.requestedAt());
        String submittedDisplay = submittedInstant != null
                ? BusinessClock.formatTimestamp(submittedInstant)
                : safe(BusinessClock.formatDate(row.requestedAt()), row.requestedAt());

        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8"/>
                  <meta name="viewport" content="width=device-width, initial-scale=1"/>
                  <title>Approve User Request — %s</title>
                  <style>
                    body{margin:0;padding:24px 14px;background:#f1f5f9;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#0f172a}
                    .card{max-width:560px;margin:0 auto;background:#ffffff;border-radius:16px;box-shadow:0 10px 30px rgba(15,23,42,.10);overflow:hidden;border:1px solid #e2e8f0}
                    .hdr{background:linear-gradient(135deg,#0f172a,#1e3a8a);color:#fff;padding:22px 24px}
                    .badge{display:inline-block;background:rgba(255,255,255,.16);color:#e0f2fe;padding:4px 10px;border-radius:999px;font-size:11px;font-weight:700;letter-spacing:.06em;text-transform:uppercase}
                    .hdr h1{margin:10px 0 4px;font-size:20px;line-height:1.3}
                    .hdr p{margin:0;color:#cbd5e1;font-size:13px}
                    .body{padding:22px 24px}
                    .pills{display:flex;flex-wrap:wrap;gap:8px;margin-bottom:16px}
                    .pill{background:#dcfce7;color:#166534;padding:4px 10px;border-radius:999px;font-size:12px;font-weight:600}
                    table.meta{width:100%%;border-collapse:collapse;margin-bottom:18px;font-size:14px}
                    table.meta td{padding:8px 0;border-bottom:1px solid #f1f5f9;vertical-align:top}
                    table.meta td.k{color:#64748b;width:38%%;font-weight:600}
                    table.meta td.v{color:#0f172a;font-weight:600;word-break:break-word}
                    label.fld{display:block;font-size:13px;font-weight:700;color:#334155;margin:12px 0 6px}
                    select,input[type=text]{width:100%%;box-sizing:border-box;padding:10px 12px;border:1px solid #cbd5e1;border-radius:10px;font-size:14px;background:#fff;color:#0f172a}
                    .actions{display:flex;gap:12px;margin-top:20px;flex-wrap:wrap}
                    button{flex:1 1 180px;border:0;border-radius:10px;padding:12px 16px;font-size:15px;font-weight:700;cursor:pointer;color:#fff}
                    button.approve{background:#16a34a}
                    button.approve:hover{background:#15803d}
                    button.reject{background:#dc2626}
                    button.reject:hover{background:#b91c1c}
                    .ft{padding:14px 24px;background:#f8fafc;border-top:1px solid #e2e8f0;font-size:12px;color:#64748b}
                  </style>
                </head>
                <body>
                  <div class="card">
                    <div class="hdr">
                      <span class="badge">%s • Online Approval</span>
                      <h1>Review Self-Registration Request</h1>
                      <p>Reviewing as Administrator: %s</p>
                    </div>
                    <div class="body">
                      <div class="pills">
                        <span class="pill">✓ Email OTP Verified</span>
                        <span class="pill">✓ Authenticator MFA Verified</span>
                      </div>
                      <table class="meta">
                        <tr><td class="k">Request ID</td><td class="v">#%d</td></tr>
                        <tr><td class="k">Full Name</td><td class="v">%s</td></tr>
                        <tr><td class="k">Username</td><td class="v">%s</td></tr>
                        <tr><td class="k">Email Address</td><td class="v">%s</td></tr>
                        <tr><td class="k">Phone / WhatsApp</td><td class="v">%s</td></tr>
                        <tr><td class="k">Submitted</td><td class="v">%s</td></tr>
                      </table>
                      <form method="POST" action="/api/auth/registration/review/confirm">
                        <input type="hidden" name="token" value="%s"/>
                        <label class="fld" for="roleSelect">Assign Workstation Role (Approve)</label>
                        <select id="roleSelect" name="role">%s</select>
                        <label class="fld" for="reasonInput">Remarks / Rejection Reason (Optional)</label>
                        <input id="reasonInput" type="text" name="reason" maxlength="250" placeholder="Enter optional approval note or denial reason"/>
                        <div class="actions">
                          <button type="submit" name="decision" value="APPROVE" class="approve">Approve &amp; Activate User</button>
                          <button type="submit" name="decision" value="REJECT" class="reject">Deny Request</button>
                        </div>
                      </form>
                    </div>
                    <div class="ft">
                      Single-use encrypted link. Administrator roles cannot be granted via self-registration.
                    </div>
                  </div>
                </body>
                </html>
                """.formatted(
                esc(companyName),
                esc(companyName),
                esc(row.recipientName()),
                row.registrationId(),
                esc(row.fullName()),
                esc(row.username()),
                esc(safe(row.email(), "Not provided")),
                esc(safe(row.phone(), "Not provided")),
                esc(submittedDisplay),
                esc(rawToken.trim()),
                roleOptions.toString()
        );
    }

    private String renderStatusHtml(String accentHex, String badge, String heading, String detail) {
        String companyName = ServerNotificationTemplateService.forJdbc(jdbc).companyName();
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8"/>
                  <meta name="viewport" content="width=device-width, initial-scale=1"/>
                  <title>%s — %s</title>
                  <style>
                    body{margin:0;padding:32px 14px;background:#f1f5f9;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#0f172a}
                    .card{max-width:520px;margin:0 auto;background:#fff;border-radius:16px;box-shadow:0 10px 30px rgba(15,23,42,.10);overflow:hidden;border:1px solid #e2e8f0}
                    .hdr{background:%s;color:#fff;padding:22px 24px}
                    .badge{display:inline-block;background:rgba(255,255,255,.20);padding:4px 10px;border-radius:999px;font-size:11px;font-weight:700;text-transform:uppercase;letter-spacing:.06em}
                    .hdr h1{margin:10px 0 0;font-size:20px;line-height:1.3}
                    .body{padding:24px;font-size:15px;line-height:1.6;color:#334155}
                    .ft{padding:14px 24px;background:#f8fafc;border-top:1px solid #e2e8f0;font-size:12px;color:#64748b}
                  </style>
                </head>
                <body>
                  <div class="card">
                    <div class="hdr">
                      <span class="badge">%s • %s</span>
                      <h1>%s</h1>
                    </div>
                    <div class="body">%s</div>
                    <div class="ft">Jasvi Enterprise ERP • Secure User Governance</div>
                  </div>
                </body>
                </html>
                """.formatted(
                esc(badge),
                esc(companyName),
                esc(accentHex),
                esc(companyName),
                esc(badge),
                esc(heading),
                esc(detail)
        );
    }

    private static void markRollbackIfActive() {
        try {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        } catch (Exception ignored) {}
    }

    private static Instant toInstant(Object obj) {
        if (obj == null) return null;
        if (obj instanceof Instant inst) return inst;
        try {
            return BusinessClock.parseTimestamp(String.valueOf(obj));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String esc(String val) {
        return HtmlUtils.htmlEscape(val == null ? "" : val);
    }

    private static String safe(String val, String fallback) {
        return val == null || val.isBlank() ? fallback : val.trim();
    }
}

package org.example.server.auth;

import org.example.server.persistence.JpaNativeRepository;
import org.example.server.persistence.entity.UserEntity;
import org.example.server.master.RoleMasterService;
import org.example.server.persistence.repository.UserRepository;
import org.example.server.security.AuthenticatedUser;
import org.example.server.security.TokenService;
import org.example.server.util.BusinessClock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.ResourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Locale;

@Service
public class AuthService {
    private static final int MAX_PASSWORD_ATTEMPTS = 3;
    private static final int MAX_MFA_ATTEMPTS = 3;
    private static final String LOCK_FAILED_PASSWORD = "FAILED_PASSWORD";
    private static final String LOCK_FAILED_MFA = "FAILED_MFA";
    private static final String LOCK_ADMIN = "ADMIN";
    private static final String LOCK_PERMANENT = "PERMANENT_LOCK";

    private final UserRepository users;
    private final RoleMasterService roleMaster;
    private final PasswordEncoder passwords;
    private final TokenService tokens;
    private final AuthOtpService otp;
    private final SmtpMailService mail;
    private final JpaNativeRepository db;
    private final TotpService totp;
    private final RegistrationCaptchaService captcha;
    private final org.example.server.security.SecurityIncidentNotifier securityIncidentNotifier;
    private final RegistrationApprovalNotificationService registrationApprovalNotificationService;
    private TransactionTemplate isolatedReadWriteTx;

    @Autowired(required = false)
    private org.example.server.licensing.LicenseVerifierService licenseVerifier;

    public record RecoveryAuthResult(boolean authenticated, String message, String username) {}

    public AuthService(UserRepository users, RoleMasterService roleMaster, PasswordEncoder passwords, TokenService tokens,
                       AuthOtpService otp, SmtpMailService mail, JpaNativeRepository db, TotpService totp, RegistrationCaptchaService captcha) {
        this(users, roleMaster, passwords, tokens, otp, mail, db, totp, captcha, null, null);
    }

    public AuthService(UserRepository users, RoleMasterService roleMaster, PasswordEncoder passwords, TokenService tokens,
                       AuthOtpService otp, SmtpMailService mail, JpaNativeRepository db, TotpService totp, RegistrationCaptchaService captcha,
                       org.example.server.security.SecurityIncidentNotifier securityIncidentNotifier) {
        this(users, roleMaster, passwords, tokens, otp, mail, db, totp, captcha, securityIncidentNotifier, null);
    }

    @Autowired
    public AuthService(UserRepository users, RoleMasterService roleMaster, PasswordEncoder passwords, TokenService tokens,
                       AuthOtpService otp, SmtpMailService mail, JpaNativeRepository db, TotpService totp, RegistrationCaptchaService captcha,
                       org.example.server.security.SecurityIncidentNotifier securityIncidentNotifier,
                       @Autowired(required = false) RegistrationApprovalNotificationService registrationApprovalNotificationService) {
        this.users = users;
        this.roleMaster = roleMaster;
        this.passwords = passwords;
        this.tokens = tokens;
        this.otp = otp;
        this.mail = mail;
        this.db = db;
        this.totp = totp;
        this.captcha = captcha;
        this.securityIncidentNotifier = securityIncidentNotifier;
        this.registrationApprovalNotificationService = registrationApprovalNotificationService;
    }

    @Autowired(required = false)
    void setTransactionManager(PlatformTransactionManager txManager) {
        if (txManager instanceof ResourceTransactionManager) {
            TransactionTemplate tpl = new TransactionTemplate(txManager);
            tpl.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.isolatedReadWriteTx = tpl;
        } else {
            this.isolatedReadWriteTx = null;
        }
    }

    private <T> T runOptionalIsolated(java.util.function.Supplier<T> work, T fallback) {
        try {
            if (isolatedReadWriteTx != null) {
                return isolatedReadWriteTx.execute(status -> work.get());
            }
            return work.get();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    @Transactional
    public AuthDtos.LoginResponse login(AuthDtos.LoginRequest request, String sourceAddress) {
        return login(request, sourceAddress, null);
    }

    @Transactional
    public AuthDtos.LoginResponse login(AuthDtos.LoginRequest request, String sourceAddress, String machineId) {
        if (machineId != null && !machineId.isBlank()) {
            String rawMachine = machineId.trim();
            String normMachine = rawMachine.replace("-", "").toUpperCase(java.util.Locale.ROOT);
            String machineQuotaError = runOptionalIsolated(() -> {
                var blockedRows = db.queryForList(
                        "SELECT status, kick_reason FROM licensed_client_registry " +
                                "WHERE (machine_id = ? OR UPPER(REPLACE(machine_id, '-', '')) = ? OR machine_id = ?) " +
                                "AND status IN ('BLOCKED', 'REVOKED')",
                        rawMachine, normMachine, normMachine
                );
                if (!blockedRows.isEmpty()) {
                    String reason = String.valueOf(blockedRows.getFirst().getOrDefault("kick_reason", "Blacklisted by Super Admin"));
                    return "Access Blocked: This workstation (ID: " + machineId + ") has been suspended/blacklisted by Jasvi Platform Authority. Reason: " + reason;
                }

                // Pillar 1: Hardware Machine Seat Quota Enforcement
                // If this machine is not yet registered, verify active workstations count has not reached max_users limit
                var registered = db.queryForList(
                        "SELECT id FROM licensed_client_registry " +
                                "WHERE (machine_id = ? OR UPPER(REPLACE(machine_id, '-', '')) = ? OR machine_id = ?) " +
                                "AND status = 'ACTIVE'",
                        rawMachine, normMachine, normMachine
                );
                if (registered.isEmpty()) {
                    Integer maxMachines = db.queryForObject(
                            "SELECT max_users FROM app_license WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1", Integer.class);
                    if (maxMachines != null && maxMachines > 0) {
                        String activeCompany = db.queryForObject(
                                "SELECT company_name FROM app_license WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1", String.class);
                        Integer activeMachines = (activeCompany != null && !activeCompany.isBlank())
                                ? db.queryForObject(
                                        "SELECT COUNT(*) FROM licensed_client_registry WHERE status = 'ACTIVE' AND machine_id <> 'AUTO_BIND_HOST' AND UPPER(TRIM(company_name)) = UPPER(TRIM(?))",
                                        Integer.class, activeCompany)
                                : db.queryForObject(
                                        "SELECT COUNT(*) FROM licensed_client_registry WHERE status = 'ACTIVE' AND machine_id <> 'AUTO_BIND_HOST'",
                                        Integer.class);
                        if (activeMachines != null && activeMachines >= maxMachines) {
                            return "Workstation Quota Reached: Your license permits " + maxMachines + " registered workstations (" + activeMachines + " currently registered). Please upgrade your tier or release an inactive workstation in Client Registry.";
                        }
                    }
                }
                return null;
            }, null);
            if (machineQuotaError != null) {
                return failedLogin(machineQuotaError);
            }
        }
        String identity = request == null || request.identity() == null ? "" : request.identity().trim();
        String raw = request == null || request.password() == null ? "" : request.password();
        String source = normalizeLoginSource(sourceAddress);
        if (identity.isBlank() || raw.isBlank()) {
            recordLoginFailure(source, identity);
            return failedLogin("Invalid email/username or password.");
        }

        UserEntity user = users.findForAuthentication(identity).orElse(null);
        if (user != null && user.isLocked()) {
            return lockedLoginResponse(user);
        }

        if (user == null) {
            if (loginBlocked(source, identity)) {
                return failedLogin("Too many sign-in attempts. Try again later.");
            }
            var pending = pendingRegistration(identity);
            if (pending != null && passwordMatches(raw, String.valueOf(pending.get("password_hash")))) {
                clearLoginThrottle(source, identity);
                long regId = pending.get("id") instanceof Number n ? n.longValue() : 0L;
                String regStatus = String.valueOf(pending.getOrDefault("status", "PENDING_ADMIN_APPROVAL")).trim().toUpperCase(Locale.ROOT);
                String regUser = String.valueOf(pending.getOrDefault("username", identity));
                String regFullName = String.valueOf(pending.getOrDefault("full_name", ""));
                String regEmail = String.valueOf(pending.getOrDefault("email", ""));
                String reqRoleCode = String.valueOf(pending.getOrDefault("requested_role", ""));
                String regRoleDisplay = reqRoleCode;
                try {
                    if (!reqRoleCode.isBlank()) regRoleDisplay = roleMaster.requireActive(reqRoleCode).displayName();
                } catch (Exception ignored) {}
                String regReason = String.valueOf(pending.getOrDefault("rejection_reason", "")).trim();
                String submittedAt = formatDbTimestamp(String.valueOf(pending.getOrDefault("requested_at_txt", "")));
                String reviewedAt = formatDbTimestamp(String.valueOf(pending.getOrDefault("reviewed_at_txt", "")));
                String statusToken = (tokens == null || regId <= 0) ? null : safeSignRegistrationStatus(regId, regUser);
                String msg = "REJECTED".equals(regStatus)
                        ? ("Registration Request Declined." + (regReason.isBlank() ? "" : " Reason: " + regReason))
                        : "Account Approval Pending. Your verified registration is awaiting administrator approval. You cannot sign in until an administrator approves your account.";
                return new AuthDtos.LoginResponse(
                        false, null, msg, null, null, false, null, null, null,
                        regId > 0 ? regId : null, regStatus, statusToken,
                        regUser, regFullName, regEmail, regRoleDisplay, regReason, submittedAt, reviewedAt
                );
            }
            recordLoginFailure(source, identity);
            return failedLogin("Invalid email/username or password.");
        }

        // Release gate: plaintext/legacy password values are never compared during sign-in.
        if (!isBcrypt(user.getPassword())) {
            audit(user.getId(), "LEGACY_PASSWORD_BLOCKED", "Legacy password format requires secure reset", user.getUsername());
            return failedLogin("This account uses a legacy password format. Reset the password before signing in.");
        }
        if (!passwordMatches(raw, user.getPassword())) {
            if (loginBlocked(source, identity)) {
                return failedLogin("Too many sign-in attempts. Try again later.");
            }
            recordLoginFailure(source, identity);
            return failedPassword(user, cleanClientIp(sourceAddress));
        }
        clearLoginThrottle(source, identity);

        if (!"APPROVED".equals(user.getApprovalStatus()) || !user.isActive())
            return failedLogin("Account Approval Pending. This account is not active for sign in.");
        if (user.isLocked()) return lockedLoginResponse(user);

        String role = normalizeRole(user.getRoleName());
        if (role.isBlank() || !roleMaster.isActive(role))
            return failedLogin("This account role is not active in Role Master.");

        if ("SUPER_ADMIN".equalsIgnoreCase(role) && licenseVerifier != null && !licenseVerifier.isHqCompanyContext()) {
            audit(user.getId(), "SUPERADMIN_TERMINAL_RESTRICTED",
                    "Blocked SuperAdmin sign-in attempt on non-HQ terminal", user.getUsername());
            return failedLogin("Super Admin sign-in is restricted to authorized Platform Owner terminals.");
        }

        if (!"SUPER_ADMIN".equalsIgnoreCase(role) && licenseVerifier != null) {
            var lic = licenseVerifier.checkLicense();
            boolean expiredRenewalEligible = lic != null
                    && lic.status() == org.example.server.licensing.LicenseVerifierService.Status.EXPIRED
                    && users.count() > 0;
            if (lic == null || (!lic.isWriteAllowed() && !expiredRenewalEligible)) {
                return failedLogin("Terminal license activation is required before signing in.");
            }
        }

        if (!"SUPER_ADMIN".equalsIgnoreCase(role)) {
            try {
                Integer maxUsers = db.queryForObject(
                        "SELECT max_users FROM app_license WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1", Integer.class);
                if (maxUsers != null && maxUsers > 0) {
                    Long activeCount = db.queryForObject(
                            "SELECT COUNT(DISTINCT user_id) FROM auth_session WHERE expires_at > CURRENT_TIMESTAMP AND user_id <> ?",
                            Long.class, user.getId());
                    if (activeCount != null && activeCount >= maxUsers) {
                        return failedLogin("Concurrent user limit reached (" + maxUsers + " active users allowed on your license). Please upgrade your tier or log out from another workstation.");
                    }
                }
            } catch (Throwable ignored) {}
        }

        boolean mfaRequired = requiresMfa(user, role);
        user.resetPasswordFailures();

        if (mfaRequired) {
            boolean enrollmentPending = enrollmentPending(user.getId());
            if (user.getTotpSecretEnc() == null || user.getTotpSecretEnc().isBlank()) {
                String email = user.getEmail() == null ? "" : user.getEmail().trim();
                TotpService.Setup setup = totp.createSetup(user.getUsername(), email);
                user.setTotpSecretEnc(setup.encryptedSecret());
                user.setMfaEnabled(true);
                markEnrollmentPending(user.getId());
                enrollmentPending = true;
                audit(user.getId(), "MFA_ENROLLMENT_PROVISIONED",
                        "Authenticator enrollment was provisioned after password verification", user.getUsername());
            }
            String challenge = totp.issueLogin(user.getId());
            if (enrollmentPending) {
                audit(user.getId(), "MFA_ENROLLMENT_CHALLENGE_ISSUED", "Authenticator enrollment verification requested", user.getUsername());
                return new AuthDtos.LoginResponse(true, payload(user), "Set up Google or Microsoft Authenticator, then verify the current 6-digit code",
                        null, null, true, challenge, "Authenticator enrollment");
            }
            audit(user.getId(), "MFA_CHALLENGE_ISSUED", "Authenticator token requested", user.getUsername());
            return new AuthDtos.LoginResponse(true, payload(user), "Enter the current 6-digit code from your authenticator app",
                    null, null, true, challenge, "Authenticator app");
        }

        return authenticatedLogin(user, role);
    }

    @Transactional
    public AuthDtos.LoginResponse completeLoginMfa(AuthDtos.LoginMfaCompleteRequest request) {
        return completeLoginMfa(request, null);
    }

    @Transactional
    public AuthDtos.LoginResponse completeLoginMfa(AuthDtos.LoginMfaCompleteRequest request, String sourceAddress) {
        if(request==null||request.challengeId()==null||request.challengeId().isBlank())throw new IllegalArgumentException("The MFA challenge is invalid or expired");
        Integer userId=totp.peekLogin(request.challengeId()); boolean authenticator=userId!=null;
        if(userId==null){ try{userId=otp.challengeUser(AuthOtpService.Purpose.LOGIN_MFA,request.challengeId());}catch(RuntimeException ignored){userId=null;} }
        if(userId==null)throw new IllegalArgumentException("The MFA challenge is invalid or expired");
        UserEntity user=users.findByIdForAuthentication(userId).orElseThrow(()->new IllegalArgumentException("The MFA challenge is invalid or expired"));
        String role=normalizeRole(user.getRoleName());
        if (user.isLocked()) return lockedLoginResponse(user);
        if(!user.isActive()||!"APPROVED".equals(user.getApprovalStatus())||role.isBlank()||!roleMaster.isActive(role)||!requiresMfa(user,role))return failedLogin("This account is not available for sign in.");
        boolean wasEnrollmentPending = authenticator && enrollmentPending(userId);
        boolean verified;
        if(authenticator){ verified=totp.verifyEncrypted(user.getTotpSecretEnc(),request.otp()); if(verified)totp.consumeLogin(request.challengeId()); }
        else { try{var v=otp.verify(AuthOtpService.Purpose.LOGIN_MFA,request.challengeId(),request.otp());verified=v.userId()!=null&&v.userId().equals(userId);}catch(IllegalArgumentException ex){verified=false;} }
        if(!verified)return failedMfa(user, cleanClientIp(sourceAddress));
        if(wasEnrollmentPending){
            clearEnrollmentPending(userId);
            audit(userId,"MFA_ENROLLMENT_COMPLETED","Authenticator enrollment verified and activated",user.getUsername());
        }
        user.resetMfaFailures();audit(userId,authenticator?"MFA_LOGIN_SUCCESS":"LEGACY_MFA_LOGIN_SUCCESS",authenticator?"Authenticator verification completed":"Existing-account email OTP verification completed",user.getUsername());return authenticatedLogin(user,role);
    }

    @Transactional
    public AuthDtos.LoginMfaEnrollmentResponse loginMfaEnrollment(AuthDtos.LoginMfaEnrollmentRequest request) {
        if(request==null||request.challengeId()==null||request.challengeId().isBlank())
            throw new IllegalArgumentException("The MFA enrollment challenge is invalid or expired");
        Integer userId=totp.peekLogin(request.challengeId());
        if(userId==null||!enrollmentPending(userId))
            throw new IllegalArgumentException("The MFA enrollment challenge is invalid or expired");
        UserEntity user=users.findByIdForAuthentication(userId).orElseThrow(()->new IllegalArgumentException("The MFA enrollment challenge is invalid or expired"));
        String role=normalizeRole(user.getRoleName());
        if(!user.isActive()||user.isLocked()||!requiresMfa(user,role))
            throw new IllegalArgumentException("This account is not available for authenticator enrollment");
        if(user.getTotpSecretEnc()==null||user.getTotpSecretEnc().isBlank())
            throw new IllegalStateException("Authenticator enrollment is not provisioned for this account");
        TotpService.Setup setup=totp.existingSetup(user.getUsername(),user.getEmail(),user.getTotpSecretEnc());
        return new AuthDtos.LoginMfaEnrollmentResponse(true,request.challengeId(),setup.manualSecret(),setup.provisioningUri(),
                "Scan the QR code with Google or Microsoft Authenticator, then enter the current 6-digit code.");
    }

    @Transactional
    public AuthDtos.LoginMfaChallengeResponse requestLoginMfaRecovery(AuthDtos.LoginMfaRecoveryRequest request) {
        if (request == null || request.challengeId() == null || request.challengeId().isBlank())
            throw new IllegalArgumentException("The MFA challenge is invalid or expired");
        Integer userId = totp.peekLogin(request.challengeId());
        if (userId == null) throw new IllegalArgumentException("The MFA challenge is invalid or expired");
        UserEntity user = users.findByIdForAuthentication(userId)
                .orElseThrow(() -> new IllegalArgumentException("The MFA challenge is invalid or expired"));
        String role = normalizeRole(user.getRoleName());
        if (!user.isActive() || user.isLocked() || !"APPROVED".equals(user.getApprovalStatus())
                || role.isBlank() || !roleMaster.isActive(role) || !requiresMfa(user, role))
            throw new IllegalArgumentException("This account is not available for authenticator recovery");
        if (enrollmentPending(userId))
            throw new IllegalStateException("Authenticator enrollment is already required. Reopen the QR setup instead of resetting again.");
        if (user.getTotpSecretEnc() == null || user.getTotpSecretEnc().isBlank())
            throw new IllegalStateException("Authenticator enrollment is already required for this account.");
        String email = user.getEmail() == null ? "" : user.getEmail().trim();
        if (email.isBlank())
            throw new IllegalStateException("No registered email is available for self-service authenticator recovery. Contact an administrator.");
        mail.requireConfigured();
        var issued = otp.issue(AuthOtpService.Purpose.MFA_RECOVERY, "user:" + userId,
                mfaRecoveryBinding(user, request.challengeId()), userId, email, mail);
        audit(userId, "MFA_RECOVERY_EMAIL_ISSUED",
                "Authenticator recovery verification was requested after password verification", user.getUsername());
        return new AuthDtos.LoginMfaChallengeResponse(true, issued.challengeId(),
                issued.sent() ? "A verification code was sent to the registered email"
                        : "Use the latest authenticator recovery code already sent",
                maskEmail(email));
    }

    @Transactional
    public AuthDtos.LoginMfaEnrollmentResponse completeLoginMfaRecovery(AuthDtos.LoginMfaRecoveryCompleteRequest request) {
        if (request == null || request.loginChallengeId() == null || request.loginChallengeId().isBlank()
                || request.recoveryChallengeId() == null || request.recoveryChallengeId().isBlank())
            throw new IllegalArgumentException("Authenticator recovery is invalid or expired");
        Integer userId = totp.peekLogin(request.loginChallengeId());
        if (userId == null) throw new IllegalArgumentException("Authenticator recovery is invalid or expired");
        UserEntity user = users.findByIdForAuthentication(userId)
                .orElseThrow(() -> new IllegalArgumentException("Authenticator recovery is invalid or expired"));
        String role = normalizeRole(user.getRoleName());
        if (!user.isActive() || user.isLocked() || !"APPROVED".equals(user.getApprovalStatus())
                || role.isBlank() || !roleMaster.isActive(role) || !requiresMfa(user, role))
            throw new IllegalArgumentException("This account is not available for authenticator recovery");
        if (enrollmentPending(userId))
            throw new IllegalStateException("Authenticator enrollment is already required. Reopen the QR setup instead of resetting again.");

        var verified = otp.verify(AuthOtpService.Purpose.MFA_RECOVERY, request.recoveryChallengeId(),
                request.otp(), mfaRecoveryBinding(user, request.loginChallengeId()));
        if (verified.userId() == null || !verified.userId().equals(userId))
            throw new IllegalArgumentException("The verification code is invalid or expired");

        TotpService.Setup setup = totp.createSetup(user.getUsername(), user.getEmail());
        // Only after the registered-email factor succeeds do we invalidate the lost phone.
        totp.invalidateUser(userId);
        tokens.revokeUser(userId);
        user.setTotpSecretEnc(setup.encryptedSecret());
        user.setMfaEnabled(true);
        user.resetMfaFailures();
        markEnrollmentPending(userId);
        String newLoginChallenge = totp.issueLogin(userId);
        audit(userId, "MFA_SELF_SERVICE_RESET_COMPLETED",
                "Old authenticator invalidated after password + registered-email verification; new enrollment required",
                user.getUsername());
        return new AuthDtos.LoginMfaEnrollmentResponse(true, newLoginChallenge, setup.manualSecret(),
                setup.provisioningUri(),
                "Registered email verified. The old authenticator is no longer valid. Scan this new QR code and verify the current 6-digit code.");
    }

    @Transactional
    public AuthDtos.LoginMfaChallengeResponse resendLoginMfa(AuthDtos.LoginMfaResendRequest request) {
        if(request==null||request.challengeId()==null||request.challengeId().isBlank())throw new IllegalArgumentException("The MFA challenge is invalid or expired");
        Integer authenticatorUser=totp.peekLogin(request.challengeId());
        if(authenticatorUser!=null)return new AuthDtos.LoginMfaChallengeResponse(true,request.challengeId(),"Authenticator codes refresh automatically every 30 seconds. Enter the current 6-digit code.","Authenticator app");
        Integer userId=otp.challengeUser(AuthOtpService.Purpose.LOGIN_MFA,request.challengeId());UserEntity user=users.findById(userId).orElseThrow(()->new IllegalArgumentException("The MFA challenge is invalid or expired"));String email=user.getEmail()==null?"":user.getEmail().trim();mail.requireConfigured();var issued=otp.issue(AuthOtpService.Purpose.LOGIN_MFA,"user:"+user.getId(),loginMfaBinding(user),user.getId(),email,mail);return new AuthDtos.LoginMfaChallengeResponse(true,issued.challengeId(),issued.sent()?"A new verification code was sent":"Use the latest verification code already sent",maskEmail(email));
    }

    private AuthDtos.LoginResponse authenticatedLogin(UserEntity user, String role) {
        user.recordSuccessfulLogin();
        var issued = tokens.issue(new AuthenticatedUser(user.getId(), user.getUsername(), role));
        audit(user.getId(), "LOGIN_SUCCESS", "Authentication completed", user.getUsername());
        return new AuthDtos.LoginResponse(true, payload(user), "OK", issued.value(), issued.expiresAt().toString(),
                false, null, null);
    }

    @Transactional
    public AuthDtos.OperationResponse completeLogin(AuthDtos.UserIdRequest request, AuthenticatedUser current) {
        if (request == null || request.userId() != current.id()) throw new SecurityException("A user can update only their own session");
        UserEntity user = users.findById(current.id()).orElseThrow(() -> new IllegalArgumentException("User not found"));
        user.recordSuccessfulLogin();
        return new AuthDtos.OperationResponse(true, "OK");
    }

    @Transactional
    public AuthDtos.OperationResponse register(AuthDtos.RegisterRequest request) {
        // Authenticated Admin/User Management only. Public self-registration never calls this path.
        if (request == null || request.username() == null || request.username().isBlank())
            return new AuthDtos.OperationResponse(false, "Username is required");
        String passwordError = passwordError(request.password());
        if (passwordError != null) return new AuthDtos.OperationResponse(false, passwordError);
        String username = request.username().trim();
        String email = request.email() == null ? "" : request.email().trim();
        if (users.existsByUsernameIgnoreCase(username))
            return new AuthDtos.OperationResponse(false, "Username is already registered");
        if (!email.isBlank() && users.existsByEmailIgnoreCase(email))
            return new AuthDtos.OperationResponse(false, "Email is already registered");

        String phone = clean(request.phone());
        if (phone != null && !phone.isBlank() && users.existsByPhone(phone))
            return new AuthDtos.OperationResponse(false, "Phone number is already registered");
        String requestedRole = normalizeRole(request.role());
        RoleMasterService.RoleDefinition role;
        try { role = roleMaster.requireActive(requestedRole); }
        catch (IllegalArgumentException ignored) { return new AuthDtos.OperationResponse(false, "Selected role is unavailable"); }

        boolean mfa = mfaForRequestedUser(role.code(), request.mfaEnabled());

        UserEntity user = new UserEntity();
        user.setUsername(username);
        user.setPassword(passwords.encode(request.password()));
        user.setFullName(request.fullName());
        user.setEmail(email);
        user.setPhone(phone);
        user.setRole(role.code());
        user.setActive(true);
        user.setApprovalStatus("APPROVED");
        user.setLocked(false);
        user.setMfaEnabled(mfa);
        user.setAccessLevel("STANDARD");
        users.saveAndFlush(user);

        if (mfa) audit(user.getId(), "MFA_ENROLLMENT_REQUIRED",
                "Authenticator enrollment required at the user's next sign-in", "SYSTEM");
        return new AuthDtos.OperationResponse(true,
                mfa ? "User registered. Authenticator enrollment is required at the next sign-in." : "User registered");
    }

    @Transactional(readOnly = true)
    public AuthDtos.CaptchaResponse registrationCaptcha(){ return captcha.issue(); }

    @Transactional(readOnly = true)
    public AuthDtos.CompanyResolutionResponse resolveRegistrationCompany(String code) {
        String cleanCode = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        List<java.util.Map<String, Object>> activeClients = List.of();
        try {
            activeClients = db.queryForList(
                    "SELECT company_name, COALESCE(company_code, '') AS company_code, COALESCE(remote_url, '') AS remote_url, status " +
                            "FROM licensed_client_registry " +
                            "WHERE UPPER(COALESCE(status, 'ACTIVE')) NOT IN ('BLOCKED', 'REVOKED', 'RELEASED') " +
                            "ORDER BY id ASC"
            );
        } catch (Exception ignored) {}

        String licensedCompany = null;
        String licensedCode = null;
        try {
            List<java.util.Map<String, Object>> licRows = db.queryForList(
                    "SELECT company_name, COALESCE(company_code, '') AS company_code FROM app_license WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1"
            );
            if (!licRows.isEmpty() && licRows.getFirst().get("company_name") != null) {
                licensedCompany = String.valueOf(licRows.getFirst().get("company_name")).trim();
                licensedCode = String.valueOf(licRows.getFirst().getOrDefault("company_code", "")).trim();
            }
        } catch (Exception ignored) {}

        if (cleanCode.isBlank()) {
            if (activeClients.size() <= 1) {
                String compName = !activeClients.isEmpty()
                        ? String.valueOf(activeClients.getFirst().get("company_name")).trim()
                        : (licensedCompany != null && !licensedCompany.isBlank() ? licensedCompany : mail.companyName());
                String compCode = !activeClients.isEmpty()
                        ? String.valueOf(activeClients.getFirst().getOrDefault("company_code", "")).trim()
                        : (licensedCode == null ? "" : licensedCode);
                return new AuthDtos.CompanyResolutionResponse(true, compCode, compName, "SINGLE", "", false,
                        "Company locked to " + compName);
            }
            return new AuthDtos.CompanyResolutionResponse(false, "", "", "MULTI", "", true,
                    "Enter the Company Code provided by your Company Administrator.");
        }

        for (var c : activeClients) {
            String rowCode = String.valueOf(c.getOrDefault("company_code", "")).trim();
            if (!rowCode.isBlank() && rowCode.equalsIgnoreCase(cleanCode)) {
                String rowName = String.valueOf(c.getOrDefault("company_name", "")).trim();
                String rowUrl = String.valueOf(c.getOrDefault("remote_url", "")).trim();
                boolean isLocalOnly = rowUrl.isBlank() || rowUrl.contains("localhost") || rowUrl.contains("127.0.0.1");
                String depMode = (licensedCompany != null && licensedCompany.equalsIgnoreCase(rowName))
                        ? "CURRENT" : (isLocalOnly ? "LOCAL" : "CLOUD");
                return new AuthDtos.CompanyResolutionResponse(true, rowCode, rowName, depMode, rowUrl,
                        activeClients.size() > 1, "Verified company: " + rowName);
            }
        }
        if (licensedCode != null && !licensedCode.isBlank() && licensedCode.equalsIgnoreCase(cleanCode)) {
            return new AuthDtos.CompanyResolutionResponse(true, licensedCode,
                    licensedCompany == null ? mail.companyName() : licensedCompany, "CURRENT", "", false,
                    "Verified company: " + (licensedCompany == null ? mail.companyName() : licensedCompany));
        }
        return new AuthDtos.CompanyResolutionResponse(false, cleanCode, "", "MULTI", "",
                activeClients.size() > 1, "No active company matched Company Code '" + cleanCode + "'. Check with your Administrator.");
    }

    @Transactional
    public AuthDtos.ChallengeResponse requestRegistrationOtp(AuthDtos.RegistrationOtpRequest request) {
        cleanupExpiredRegistrations();
        String validation=publicRegistrationError(request==null?null:request.username(),request==null?null:request.fullName(),request==null?null:request.email(),request==null?null:request.phone(),request==null?null:request.role());
        if(validation!=null)return new AuthDtos.ChallengeResponse(false,null,validation);
        var resolvedCompany = resolveRegistrationCompany(request == null ? null : request.companyCode());
        if (resolvedCompany.codeRequired() && !resolvedCompany.found()) {
            return new AuthDtos.ChallengeResponse(false, null, resolvedCompany.message());
        }
        if(request==null || !captcha.verify(request.captchaChallengeId(),request.captchaAnswer()))
            return new AuthDtos.ChallengeResponse(false,null,"CAPTCHA verification failed or expired. Refresh the CAPTCHA and try again.");
        String username=request.username().trim(), email=request.email().trim(), role=normalizeRole(request.role());
        if("ADMIN".equals(role))return new AuthDtos.ChallengeResponse(false,null,"Administrator accounts cannot be created through self-registration.");
        if(users.existsByUsernameIgnoreCase(username)||openRegistrationExists("username",username))return new AuthDtos.ChallengeResponse(false,null,"Username is already registered or awaiting approval");
        if(users.existsByEmailIgnoreCase(email)||openRegistrationExists("email",email))return new AuthDtos.ChallengeResponse(false,null,"Email is already registered or awaiting approval");
        String phone=request.phone()==null?"":request.phone().trim();
        if(users.existsByPhone(phone)||openRegistrationExists("phone",phone))return new AuthDtos.ChallengeResponse(false,null,"Phone number is already registered or awaiting approval");
        mail.requireConfigured();
        var issued=otp.issue(AuthOtpService.Purpose.REGISTRATION,email.toLowerCase(Locale.ROOT),registrationBinding(username,email,role,true),null,email,mail);
        return new AuthDtos.ChallengeResponse(true,issued.challengeId(),issued.sent()?"Verification code sent to your email":"A verification code was already sent. Please use the latest code");
    }

    @Transactional
    public AuthDtos.RegistrationMfaSetupResponse verifyRegistrationEmail(AuthDtos.RegistrationEmailVerifyRequest request) {
        return verifyRegistrationEmail(request, null);
    }

    @Transactional
    public AuthDtos.RegistrationMfaSetupResponse verifyRegistrationEmail(AuthDtos.RegistrationEmailVerifyRequest request, String machineId) {
        cleanupExpiredRegistrations();
        String validation=publicRegistrationError(request==null?null:request.username(),request==null?null:request.fullName(),request==null?null:request.email(),request==null?null:request.phone(),request==null?null:request.role());
        if(validation!=null)throw new IllegalArgumentException(validation);
        var resolvedCompany = resolveRegistrationCompany(request == null ? null : request.companyCode());
        if (resolvedCompany.codeRequired() && !resolvedCompany.found()) {
            throw new IllegalArgumentException(resolvedCompany.message());
        }
        String companyName = resolvedCompany.found() && !resolvedCompany.companyName().isBlank()
                ? resolvedCompany.companyName()
                : (request != null && request.companyName() != null && !request.companyName().isBlank() ? request.companyName().trim() : mail.companyName());
        String companyCode = resolvedCompany.found() ? resolvedCompany.companyCode()
                : (request != null && request.companyCode() != null ? request.companyCode().trim().toUpperCase(Locale.ROOT) : "");
        String cleanMachineId = machineId == null ? "" : machineId.trim();
        String passwordError=passwordError(request.password());if(passwordError!=null)throw new IllegalArgumentException(passwordError);
        String username=request.username().trim(),email=request.email().trim(),role=normalizeRole(request.role());
        if("ADMIN".equals(role))throw new SecurityException("Administrator accounts cannot be created through self-registration.");
        otp.verify(AuthOtpService.Purpose.REGISTRATION,request.challengeId(),request.otp(),registrationBinding(username,email,role,true));
        if(users.existsByUsernameIgnoreCase(username)||openRegistrationExists("username",username))throw new IllegalArgumentException("Username is already registered or awaiting approval");
        if(users.existsByEmailIgnoreCase(email)||openRegistrationExists("email",email))throw new IllegalArgumentException("Email is already registered or awaiting approval");
        String phone=request.phone()==null?"":request.phone().trim();
        if(users.existsByPhone(phone)||openRegistrationExists("phone",phone))throw new IllegalArgumentException("Phone number is already registered or awaiting approval");
        var setup=totp.createSetup(username,email);
        Long id=db.queryForObject("INSERT INTO registration_request(username,password_hash,full_name,email,phone,requested_role,totp_secret_enc,email_verified,mfa_verified,status,requested_at,expires_at,mfa_attempts,row_version,company_name,company_code,machine_id) VALUES(?,?,?,?,?,?,?,1,0,'MFA_ENROLLMENT_PENDING',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP + INTERVAL '30 minutes',0,0,?,?,?) RETURNING id",Long.class,username,passwords.encode(request.password()),request.fullName().trim(),email,clean(request.phone()),role,setup.encryptedSecret(),companyName,companyCode,cleanMachineId);
        return new AuthDtos.RegistrationMfaSetupResponse(true,id,setup.manualSecret(),setup.provisioningUri(),"Email verified. Add " + companyName + " to Google Authenticator or Microsoft Authenticator, then enter the current 6-digit code.");
    }

    @Transactional
    public AuthDtos.OperationResponse completeRegistrationMfa(AuthDtos.RegistrationMfaCompleteRequest request){
        if(request==null||request.registrationId()<=0)
            return new AuthDtos.OperationResponse(false,"Registration request is invalid");
        cleanupExpiredRegistrations();
        var row=db.queryForMap("""
                SELECT id,totp_secret_enc,status,username,COALESCE(full_name,'') full_name,email,COALESCE(phone,'') phone,COALESCE(requested_role,'') requested_role,COALESCE(mfa_attempts,0) mfa_attempts,expires_at,COALESCE(company_name,'') company_name,COALESCE(company_code,'') company_code
                FROM registration_request WHERE id=? FOR UPDATE
                """,request.registrationId());
        String status=String.valueOf(row.get("status"));
        if(!"MFA_ENROLLMENT_PENDING".equals(status))
            return new AuthDtos.OperationResponse(false,"This registration request has already been submitted, expired, or processed");
        Boolean active=db.queryForObject("SELECT expires_at>CURRENT_TIMESTAMP FROM registration_request WHERE id=?",Boolean.class,request.registrationId());
        if(!Boolean.TRUE.equals(active)){
            db.update("UPDATE registration_request SET status='EXPIRED',row_version=row_version+1 WHERE id=? AND status='MFA_ENROLLMENT_PENDING'",request.registrationId());
            return new AuthDtos.OperationResponse(false,"Authenticator enrollment expired. Start registration again.");
        }
        int attempts=row.get("mfa_attempts") instanceof Number n?n.intValue():0;
        if(!totp.verifyEncrypted(String.valueOf(row.get("totp_secret_enc")),request.otp())){
            int next=attempts+1;
            if(next>=MAX_MFA_ATTEMPTS){
                db.update("UPDATE registration_request SET mfa_attempts=?,mfa_last_attempt_at=CURRENT_TIMESTAMP,status='EXPIRED',row_version=row_version+1 WHERE id=?",
                        next,request.registrationId());
                return new AuthDtos.OperationResponse(false,"Too many incorrect authenticator codes. Start registration again.");
            }
            db.update("UPDATE registration_request SET mfa_attempts=?,mfa_last_attempt_at=CURRENT_TIMESTAMP,row_version=row_version+1 WHERE id=?",
                    next,request.registrationId());
            return new AuthDtos.OperationResponse(false,"Authenticator code is incorrect or expired.");
        }
        db.update("UPDATE registration_request SET mfa_verified=1,status='PENDING_ADMIN_APPROVAL',mfa_attempts=0,mfa_last_attempt_at=CURRENT_TIMESTAMP,expires_at=NULL,row_version=row_version+1 WHERE id=?",
                request.registrationId());
        db.update("INSERT INTO notifications(title,message,severity,category,is_read,target_fxml,reference_no,module_key,record_id,action_code,created_at) VALUES(?,?,?,?,0,?,?,?,?,?,?)",
                "New User Approval Required", String.valueOf(row.get("username"))+" completed email and authenticator verification and is awaiting Admin approval.",
                "INFO","SECURITY","/fxml/pages/RegistrationApprovals.fxml",String.valueOf(request.registrationId()),"USER_REGISTRATION",request.registrationId(),"REVIEW",System.currentTimeMillis());
        auditRegistration(request.registrationId(),"REGISTRATION_PENDING_APPROVAL","Email and authenticator verified; awaiting administrator approval",String.valueOf(row.get("username")));
        String username=String.valueOf(row.get("username"));
        boolean alertsDispatched=false;
        if(registrationApprovalNotificationService!=null){
            alertsDispatched=registrationApprovalNotificationService.issueTokensAndScheduleAdminAlerts(
                    request.registrationId(),
                    row.get("full_name")==null?"":String.valueOf(row.get("full_name")).trim(),
                    username,
                    row.get("email")==null?"":String.valueOf(row.get("email")).trim(),
                    row.get("phone")==null?"":String.valueOf(row.get("phone")).trim(),
                    row.get("requested_role")==null?"":String.valueOf(row.get("requested_role")).trim(),
                    row.get("company_name")==null?"":String.valueOf(row.get("company_name")).trim(),
                    row.get("company_code")==null?"":String.valueOf(row.get("company_code")).trim()
            );
        }
        String statusToken=tokens==null?null:safeSignRegistrationStatus(request.registrationId(),username);
        String submittedAt=BusinessClock.formatTimestamp(BusinessClock.nowUtc());
        return new AuthDtos.OperationResponse(true,"Registration submitted successfully. Your account is awaiting administrator approval. You cannot sign in until it is approved.",null,statusToken,alertsDispatched,submittedAt);
    }

    /** Returns live approval status for a submitted self-registration after verifying the HMAC status proof. */
    @Transactional(readOnly=true)
    public AuthDtos.RegistrationStatusResponse getRegistrationStatus(long registrationId,String statusToken){
        if(registrationId<=0||statusToken==null||statusToken.isBlank()){
            return new AuthDtos.RegistrationStatusResponse(false,registrationId,"UNAUTHORIZED","","","", "","","",false,"","");
        }
        List<AuthDtos.RegistrationStatusResponse> rows=db.query("""
                SELECT id,username,COALESCE(full_name,''),COALESCE(requested_role,''),status,COALESCE(rejection_reason,''),COALESCE(CAST(requested_at AS TEXT),''),COALESCE(CAST(reviewed_at AS TEXT),''),COALESCE(company_name,''),COALESCE(company_code,''),COALESCE(notified_admins,'')
                  FROM registration_request WHERE id=?
                """,(r,idx)->new AuthDtos.RegistrationStatusResponse(
                true,r.getLong(1),r.getString(5),r.getString(2),r.getString(3),
                r.getString(4),"","",r.getString(6),false,
                formatDbTimestamp(r.getString(7)),formatDbTimestamp(r.getString(8)),
                safeStr(r.getString(9)),safeStr(r.getString(10)),safeStr(r.getString(11))),registrationId);
        if(rows.isEmpty()){
            return new AuthDtos.RegistrationStatusResponse(false,registrationId,"NOT_FOUND","","","","","","",false,"","");
        }
        var base=rows.getFirst();
        if(tokens==null||!tokens.verifyPurposeSignature("REG_STATUS",registrationId+":"+base.username(),statusToken.trim())){
            return new AuthDtos.RegistrationStatusResponse(false,registrationId,"UNAUTHORIZED","","","","","","",false,"","");
        }
        String assignedRole=base.requestedRole();
        String mfaReq="Password + Authenticator MFA";
        if("APPROVED".equalsIgnoreCase(base.status())){
            List<String[]> userInfo=db.query("SELECT COALESCE(role,''),COALESCE(mfa_enabled,1) FROM users WHERE LOWER(username)=LOWER(?) LIMIT 1",
                    (r,i)->new String[]{r.getString(1),r.getInt(2)==1?"Password + Authenticator MFA Required":"Password Only (Per Company MFA Policy)"},base.username());
            if(!userInfo.isEmpty()){
                String roleCode=userInfo.getFirst()[0];
                try{assignedRole=roleMaster.requireActive(roleCode).displayName();}catch(Exception ignored){assignedRole=roleCode;}
                mfaReq=userInfo.getFirst()[1];
            }
        }
        Long tokenCount=db.queryForObject("SELECT COUNT(*) FROM registration_approval_action WHERE registration_id=?",Long.class,registrationId);
        boolean dispatched=tokenCount!=null&&tokenCount>0;
        return new AuthDtos.RegistrationStatusResponse(true,base.registrationId(),base.status(),base.username(),base.fullName(),
                base.requestedRole(),assignedRole,mfaReq,base.rejectionReason(),dispatched,base.submittedAt(),base.reviewedAt(),
                base.companyName(),base.companyCode(),base.notifiedAdmins());
    }

    private static String safeStr(String s) { return s == null ? "" : s.trim(); }

    private String safeSignRegistrationStatus(long registrationId,String username){
        try{return tokens.signPurposePayload("REG_STATUS",registrationId+":"+(username==null?"":username));}
        catch(Exception ignored){return null;}
    }

    private static String formatDbTimestamp(String raw){
        if(raw==null||raw.isBlank())return "";
        try{return BusinessClock.formatTimestamp(BusinessClock.parseTimestamp(raw));}
        catch(Exception ignored){return BusinessClock.formatDate(raw);}
    }

    private boolean isSuperAdminUser(UserEntity user) {
        if (user == null) return false;
        String role = normalizeRole(user.getRoleName());
        return "SUPER_ADMIN".equalsIgnoreCase(role) || "superadmin".equalsIgnoreCase(user.getUsername());
    }

    private boolean isAdminUser(UserEntity user) {
        if (user == null) return false;
        String role = normalizeRole(user.getRoleName());
        return "ADMIN".equalsIgnoreCase(role) || "SUPER_ADMIN".equalsIgnoreCase(role)
                || "admin".equalsIgnoreCase(user.getUsername()) || "superadmin".equalsIgnoreCase(user.getUsername());
    }

    private boolean isResetToday(String lastResetUtc) {
        if (lastResetUtc == null || lastResetUtc.isBlank()) return false;
        String todayLocal = BusinessClock.today().toString();
        String todayUtc = BusinessClock.nowUtcText().substring(0, 10);
        return lastResetUtc.startsWith(todayLocal) || lastResetUtc.startsWith(todayUtc);
    }

    private String validatePasswordHistory(int userId, String newRawPassword, String currentHashedPassword) {
        if (currentHashedPassword != null && passwordMatches(newRawPassword, currentHashedPassword)) {
            return "New password cannot be identical to your current password.";
        }
        List<String> history = runOptionalIsolated(() -> db.query(
                "SELECT password_hash FROM user_password_history WHERE user_id=? ORDER BY id DESC LIMIT 3",
                (rs, i) -> rs.getString(1),
                userId
        ), List.of());
        if (history != null) {
            for (String oldHash : history) {
                if (oldHash != null && passwordMatches(newRawPassword, oldHash)) {
                    return "Password security policy: You cannot reuse any of your last 3 previous passwords. Please choose a new, unique password.";
                }
            }
        }
        return null;
    }

    private void recordPasswordHistory(int userId, String passwordHash) {
        runOptionalIsolated(() -> {
            db.update("INSERT INTO user_password_history(user_id, password_hash, created_at) VALUES(?, ?, CURRENT_TIMESTAMP)", userId, passwordHash);
            db.update("DELETE FROM user_password_history WHERE user_id=? AND id NOT IN (SELECT id FROM user_password_history WHERE user_id=? ORDER BY id DESC LIMIT 5)", userId, userId);
            return null;
        }, null);
    }

    @Transactional
    public AuthDtos.ChallengeResponse requestPasswordReset(AuthDtos.PasswordResetOtpRequest request) {
        String identity = request == null || request.identity() == null ? "" : request.identity().trim();
        if (identity.isBlank()) return new AuthDtos.ChallengeResponse(false, null, "Email, username or mobile is required");
        if (request.captchaChallengeId() == null || request.captchaChallengeId().isBlank()
                || request.captchaAnswer() == null || request.captchaAnswer().isBlank()
                || !captcha.verify(request.captchaChallengeId(), request.captchaAnswer())) {
            return new AuthDtos.ChallengeResponse(false, null, "CAPTCHA verification failed or expired. Refresh the CAPTCHA and try again.");
        }
        mail.requireConfigured();
        UserEntity user = users.findActiveByIdentityIncludingLocked(identity).orElse(null);
        if (user == null) {
            return new AuthDtos.ChallengeResponse(false, null,
                    "No active account found for username, email or mobile: '" + identity + "'. Please check your spelling or contact an Administrator.");
        }
        boolean isSuperAdmin = isSuperAdminUser(user);
        if (!isSuperAdmin) {
            boolean isAdmin = isAdminUser(user);
            String contact = isAdmin ? "Super Admin" : "an Administrator";
            if (LOCK_PERMANENT.equals(user.getLockReason()) || LOCK_ADMIN.equals(user.getLockReason())) {
                return new AuthDtos.ChallengeResponse(false, null,
                        "This account has been permanently locked. Self-service password reset is disabled. Please contact " + contact + " to unlock your account.");
            }
            if (isResetToday(user.getLastPasswordResetUtc())) {
                return new AuthDtos.ChallengeResponse(false, null,
                        "Password reset limit reached. You can only reset your password once per day. Please contact " + contact + " for assistance.");
            }
        }
        String recipient = user.getEmail() == null ? "" : user.getEmail().trim();
        if (recipient.isEmpty()) {
            return new AuthDtos.ChallengeResponse(false, null,
                    "This account does not have a registered email address on file. Please contact an Administrator to reset your password.");
        }
        String key = "user:" + user.getId();
        var issued = otp.issue(AuthOtpService.Purpose.PASSWORD_RESET, key, "", user.getId(), recipient, mail);
        String resetRole = normalizeRole(user.getRoleName());
        boolean mfaRequired = requiresMfa(user, resetRole);
        boolean pendingEnrollment = mfaRequired && enrollmentPending(user.getId());
        boolean totpRequired = mfaRequired && !pendingEnrollment && hasText(user.getTotpSecretEnc());
        return new AuthDtos.ChallengeResponse(true, issued.challengeId(),
                "A 6-digit reset code has been sent to your registered email (" + maskEmail(recipient) + ").",
                totpRequired);
    }

    @Transactional
    public AuthDtos.OperationResponse completePasswordReset(AuthDtos.PasswordResetCompleteRequest request) {
        return completePasswordReset(request, null);
    }

    @Transactional
    public AuthDtos.OperationResponse completePasswordReset(AuthDtos.PasswordResetCompleteRequest request, String sourceAddress) {
        if (request == null) return new AuthDtos.OperationResponse(false, "Invalid password reset request");
        String passwordError = passwordError(request.password());
        if (passwordError != null) return new AuthDtos.OperationResponse(false, passwordError);
        String clientIp = cleanClientIp(sourceAddress);

        AuthOtpService.Verified verified;
        try {
            verified = otp.verifyWithoutConsume(AuthOtpService.Purpose.PASSWORD_RESET, request.challengeId(), request.otp(), "");
        } catch (Exception ex) {
            Integer targetUserId = null;
            try {
                targetUserId = otp.challengeUser(AuthOtpService.Purpose.PASSWORD_RESET, request.challengeId());
            } catch (Exception ignored) {}
            if (targetUserId != null) {
                UserEntity targetUser = users.findById(targetUserId).orElse(null);
                if (targetUser != null && isAdminUser(targetUser) && !isSuperAdminUser(targetUser)) {
                    String contact = "Super Admin";
                    if (targetUser.isLocked()) {
                        String ticketId = escalateOrReusePermanentTicket(targetUser,
                                "Incorrect OTP during password recovery on locked account", clientIp);
                        otp.invalidate(AuthOtpService.Purpose.PASSWORD_RESET, "user:" + targetUserId);
                        return permanentLockResetResponse(
                                "Verification failed. Because this account was already locked, your ID is now permanently locked.",
                                contact, ticketId);
                    }
                    int attempt = targetUser.recordFailedMfaAttempt();
                    audit(targetUser.getId(), "PASSWORD_RESET_OTP_FAILED",
                            "Incorrect OTP during password reset (attempt " + attempt + " of " + MAX_MFA_ATTEMPTS + ")",
                            targetUser.getUsername());
                    if (attempt >= MAX_MFA_ATTEMPTS) {
                        String ticketId = escalatePermanentLock(targetUser,
                                "Three incorrect OTP attempts during password reset", clientIp);
                        otp.invalidate(AuthOtpService.Purpose.PASSWORD_RESET, "user:" + targetUserId);
                        return permanentLockResetResponse(
                                "Incorrect verification code. Failed attempt 3 of 3. Your Administrator account has been permanently locked.",
                                contact, ticketId);
                    }
                    String suffix = attempt == MAX_MFA_ATTEMPTS - 1
                            ? " Warning: One attempt remains before your account is permanently locked and Super Admin is notified." : "";
                    return new AuthDtos.OperationResponse(false,
                            "The verification code is incorrect. Failed attempt " + attempt + " of " + MAX_MFA_ATTEMPTS + "." + suffix);
                }
            }
            return new AuthDtos.OperationResponse(false, "The verification code is invalid or expired.");
        }

        if (verified.userId() == null) throw new IllegalArgumentException("The verification code is invalid or expired");
        UserEntity user = users.findById(verified.userId()).orElseThrow(() -> new IllegalArgumentException("The verification code is invalid or expired"));
        boolean isSuperAdmin = isSuperAdminUser(user);
        boolean isAdmin = isAdminUser(user);
        String contact = isAdmin ? "Super Admin" : "an Administrator";

        if (!isSuperAdmin) {
            if (LOCK_PERMANENT.equals(user.getLockReason()) || LOCK_ADMIN.equals(user.getLockReason())) {
                String activeTicket = LOCK_PERMANENT.equals(user.getLockReason()) ? findActiveIncidentTicketId(user.getId()) : null;
                return new AuthDtos.OperationResponse(false,
                        "This account is permanently locked. Self-service password reset is disabled. Please contact " + contact + ".",
                        activeTicket);
            }

            if (isResetToday(user.getLastPasswordResetUtc())) {
                return new AuthDtos.OperationResponse(false, "Password reset limit reached. You can only reset your password once per day. Please contact " + contact + " for assistance.");
            }
        }

        String role = normalizeRole(user.getRoleName());
        boolean mfaRequired = requiresMfa(user, role);
        boolean pendingEnrollment = mfaRequired && enrollmentPending(user.getId());
        if (mfaRequired && !pendingEnrollment && user.getTotpSecretEnc() != null && !user.getTotpSecretEnc().isBlank()) {
            if (!totp.verifyEncrypted(user.getTotpSecretEnc(), request.totp())) {
                boolean wasLocked = user.isLocked();
                if (wasLocked && isAdmin && !isSuperAdmin) {
                    String ticketId = escalateOrReusePermanentTicket(user,
                            "Incorrect authenticator code during password recovery on locked account", clientIp);
                    otp.invalidate(AuthOtpService.Purpose.PASSWORD_RESET, "user:" + user.getId());
                    return permanentLockResetResponse(
                            "Verification failed. Because this account was already locked, your ID is now permanently locked.",
                            contact, ticketId);
                }
                int attempt = user.recordFailedMfaAttempt();
                audit(user.getId(), "PASSWORD_RESET_MFA_FAILED", "Incorrect authenticator code during reset (attempt " + attempt + " of " + MAX_MFA_ATTEMPTS + ")", user.getUsername());
                if (attempt >= MAX_MFA_ATTEMPTS) {
                    if (isAdmin && !isSuperAdmin) {
                        String ticketId = escalatePermanentLock(user,
                                "Three incorrect MFA verification-code attempts during password reset", clientIp);
                        otp.invalidate(AuthOtpService.Purpose.PASSWORD_RESET, "user:" + user.getId());
                        return permanentLockResetResponse(
                                "Incorrect authenticator code. Failed attempt 3 of 3. Your account has been permanently locked.",
                                contact, ticketId);
                    }
                    if (!isSuperAdmin) {
                        lockAccount(user, LOCK_FAILED_MFA, "Three incorrect MFA verification-code attempts during password reset");
                        otp.invalidate(AuthOtpService.Purpose.PASSWORD_RESET, "user:" + user.getId());
                        return new AuthDtos.OperationResponse(false,
                                "Incorrect authenticator code. Failed attempt 3 of 3. Your account has been locked. Contact " + contact + ".");
                    }
                }
                String suffix = attempt == MAX_MFA_ATTEMPTS - 1
                        ? " Warning: One attempt remains before this account is permanently locked." : "";
                return new AuthDtos.OperationResponse(false, "Authenticator code is incorrect. Failed attempt " + attempt + " of " + MAX_MFA_ATTEMPTS + "." + suffix);
            }
        }

        if (!isSuperAdmin) {
            String historyError = validatePasswordHistory(user.getId(), request.password(), user.getPassword());
            if (historyError != null) {
                return new AuthDtos.OperationResponse(false, historyError);
            }
        }

        otp.consume(AuthOtpService.Purpose.PASSWORD_RESET, request.challengeId());
        String encoded = passwords.encode(request.password());
        user.setPassword(encoded);
        user.setLastPasswordResetUtc(BusinessClock.nowUtcText());
        user.setForcePasswordChange(false);
        recordPasswordHistory(user.getId(), encoded);
        user.resetPasswordFailures();
        user.resetMfaFailures();
        String prior = user.getLockReason();
        user.clearAutomaticLock();
        tokens.revokeUser(user.getId());
        String resetDetail = pendingEnrollment
                ? "Password reset completed through email OTP; authenticator re-enrollment remains required"
                : mfaRequired ? "Password reset completed through email OTP + authenticator"
                : "Password reset completed through email OTP under current MFA policy";
        audit(user.getId(), "PASSWORD_RESET_COMPLETED", resetDetail, user.getUsername());
        if (LOCK_ADMIN.equals(prior) && user.isLocked()) return new AuthDtos.OperationResponse(true, "Password updated. This account remains locked by an administrator.");
        return new AuthDtos.OperationResponse(true, "Password updated successfully. Automatic sign-in lock cleared.");
    }

    @Transactional(readOnly = true)
    public List<AuthDtos.RoleOption> loginRoles() {
        return roleMaster.activeRoles().stream()
                .filter(value -> !"SUPER_ADMIN".equalsIgnoreCase(value.code()))
                .map(value -> new AuthDtos.RoleOption(value.code(), value.displayName()))
                .toList();
    }

    @Transactional
    public RecoveryAuthResult verifySuperAdminRecoveryCredentials(String rawIdentity, String rawPassword, String otpCode, String sourceAddress) {
        String identity = rawIdentity == null ? "" : rawIdentity.trim();
        String password = rawPassword == null ? "" : rawPassword;
        String source = normalizeLoginSource(sourceAddress);
        if (identity.isBlank() || password.isBlank()) {
            recordLoginFailure(source, identity);
            return new RecoveryAuthResult(false, "SuperAdmin username and password are required.", null);
        }
        UserEntity user = users.findForAuthentication(identity).orElse(null);
        if (user == null) {
            if (loginBlocked(source, identity)) {
                return new RecoveryAuthResult(false, "Too many attempts. Try again later.", null);
            }
            recordLoginFailure(source, identity);
            return new RecoveryAuthResult(false, "Invalid SuperAdmin credentials.", null);
        }
        if (user.isLocked()) {
            return new RecoveryAuthResult(false, "Account is locked. Use security recovery link or wait before trying again.", null);
        }
        if (!"APPROVED".equals(user.getApprovalStatus()) || !user.isActive()) {
            return new RecoveryAuthResult(false, "SuperAdmin account is inactive.", null);
        }
        if (!isBcrypt(user.getPassword()) || !passwordMatches(password, user.getPassword())) {
            if (loginBlocked(source, identity)) {
                return new RecoveryAuthResult(false, "Too many attempts. Try again later.", null);
            }
            recordLoginFailure(source, identity);
            return new RecoveryAuthResult(false, failedPassword(user, cleanClientIp(sourceAddress)).message(), null);
        }
        clearLoginThrottle(source, identity);
        String role = normalizeRole(user.getRoleName());
        if (!"SUPER_ADMIN".equalsIgnoreCase(role)) {
            audit(user.getId(), "OWNER_RECOVERY_DENIED", "Non-SuperAdmin attempted owner license recovery", user.getUsername());
            return new RecoveryAuthResult(false, "Access restricted to Platform Super Admin account.", null);
        }
        boolean mfaRequired = requiresMfa(user, role);
        boolean hasTotp = user.getTotpSecretEnc() != null && !user.getTotpSecretEnc().isBlank();
        boolean enrolled = hasTotp && !enrollmentPending(user.getId());
        if (mfaRequired && enrolled) {
            if (otpCode == null || otpCode.isBlank() || !totp.verifyEncrypted(user.getTotpSecretEnc(), otpCode.trim())) {
                failedMfa(user, cleanClientIp(sourceAddress));
                return new RecoveryAuthResult(false, "Valid 6-digit authenticator code is required for SuperAdmin recovery.", null);
            }
            user.resetMfaFailures();
        }
        user.resetPasswordFailures();
        audit(user.getId(), "OWNER_RECOVERY_AUTHENTICATED", "SuperAdmin verified credentials for terminal recovery", user.getUsername());
        return new RecoveryAuthResult(true, "Verified", user.getUsername());
    }

    @Transactional(readOnly = true)
    public List<AuthDtos.RoleOption> registrationRoles() {
        try {
            RoleMasterService.RoleDefinition role = roleMaster.selfRegistrationRole();
            return List.of(new AuthDtos.RoleOption(role.code(), role.displayName()));
        } catch (IllegalStateException unavailable) {
            return List.of();
        }
    }

    @Transactional
    public AuthDtos.ChangePasswordResponse changePassword(AuthDtos.ChangePasswordRequest request, AuthenticatedUser current) {
        if (request == null || request.userId() != current.id()) throw new SecurityException("A user can change only their own password");
        String error = passwordError(request.password());
        if (error != null) return new AuthDtos.ChangePasswordResponse(false, error);
        UserEntity user = users.findById(current.id()).orElseThrow(() -> new IllegalArgumentException("User not found"));
        if (!passwordMatches(request.currentPassword(), user.getPassword())) {
            return new AuthDtos.ChangePasswordResponse(false, "Current password is incorrect");
        }
        boolean isSuperAdmin = "SUPER_ADMIN".equalsIgnoreCase(current.role()) || "superadmin".equalsIgnoreCase(current.username());
        if (!isSuperAdmin) {
            String historyError = validatePasswordHistory(current.id(), request.password(), user.getPassword());
            if (historyError != null) return new AuthDtos.ChangePasswordResponse(false, historyError);
        }
        String encoded = passwords.encode(request.password());
        user.setPassword(encoded);
        user.setLastPasswordResetUtc(BusinessClock.nowUtcText());
        user.setForcePasswordChange(false);
        users.saveAndFlush(user);
        recordPasswordHistory(user.getId(), encoded);
        tokens.revokeUser(user.getId());
        var newSession = tokens.issue(new AuthenticatedUser(user.getId(), user.getUsername(), normalizeRole(user.getRoleName())));
        return new AuthDtos.ChangePasswordResponse(true, "Password updated successfully.", newSession.value(), newSession.expiresAt().toString());
    }

    @Transactional
    public AuthDtos.SessionExtendResponse extendSession(String currentToken, AuthenticatedUser current) {
        if (current == null) throw new SecurityException("Authentication required");
        UserEntity user = users.findById(current.id()).orElseThrow(() -> new IllegalArgumentException("User not found"));
        if (!user.isActive() || user.isLocked() || !"APPROVED".equals(user.getApprovalStatus()))
            throw new SecurityException("Account is not available for session extension");
        var issued = tokens.issue(new AuthenticatedUser(user.getId(), user.getUsername(), normalizeRole(user.getRoleName())));
        tokens.revoke(currentToken);
        audit(user.getId(), "SESSION_EXTENDED", "Idle-timeout session extended", user.getUsername());
        return new AuthDtos.SessionExtendResponse(true, "Session extended", issued.value(), issued.expiresAt().toString());
    }

    public void logout(String token, AuthenticatedUser current, String reason) {
        if (current != null) {
            String action = "AUTO_LOGOUT_IDLE".equalsIgnoreCase(reason) ? "AUTO_LOGOUT_IDLE" : "MANUAL_LOGOUT";
            audit(current.id(), action, action.equals("AUTO_LOGOUT_IDLE") ? "Session ended after inactivity timeout" : "User signed out", current.username());
        }
        tokens.revoke(token);
    }

    private AuthDtos.LoginResponse failedLogin(String message) {
        return new AuthDtos.LoginResponse(false, null, message, null, null, false, null, null);
    }

    private AuthDtos.LoginResponse failedPassword(UserEntity user, String clientIp) {
        int attempt = user.recordFailedPasswordAttempt();
        audit(user.getId(), "LOGIN_FAILED", "Incorrect password attempt " + attempt + " of " + MAX_PASSWORD_ATTEMPTS, user.getUsername());
        boolean isAdmin = isAdminUser(user);
        String contact = isAdmin ? "Super Admin" : "an Administrator";
        if (attempt >= MAX_PASSWORD_ATTEMPTS) {
            String ticketId = applyRecoverableOrPermanentThresholdLock(
                    user, LOCK_FAILED_PASSWORD, "Three incorrect password attempts", clientIp);
            return thresholdLockLoginResponse(
                    "Incorrect password. Failed attempt 3 of 3. ", user, isAdmin, contact, ticketId);
        }
        if (attempt == MAX_PASSWORD_ATTEMPTS - 1) {
            return failedLogin("Invalid email/username or password. Failed attempt " + attempt + " of " + MAX_PASSWORD_ATTEMPTS + ". Warning: One attempt remains before this account is locked.");
        }
        return failedLogin("Invalid email/username or password. Failed attempt " + attempt + " of " + MAX_PASSWORD_ATTEMPTS + ".");
    }

    private AuthDtos.LoginResponse failedMfa(UserEntity user, String clientIp) {
        int attempt = user.recordFailedMfaAttempt();
        audit(user.getId(), "MFA_LOGIN_FAILED", "Incorrect sign-in verification code (attempt " + attempt + " of " + MAX_MFA_ATTEMPTS + ")", user.getUsername());
        boolean isAdmin = isAdminUser(user);
        String contact = isAdmin ? "Super Admin" : "an Administrator";
        if (attempt >= MAX_MFA_ATTEMPTS) {
            String ticketId = applyRecoverableOrPermanentThresholdLock(
                    user, LOCK_FAILED_MFA, "Three incorrect MFA verification-code attempts", clientIp);
            otp.invalidate(AuthOtpService.Purpose.LOGIN_MFA, "user:" + user.getId());
            return thresholdLockLoginResponse(
                    "Incorrect verification code. Failed attempt 3 of 3. ", user, isAdmin, contact, ticketId);
        }
        String suffix = attempt == MAX_MFA_ATTEMPTS - 1
                ? " Warning: One attempt remains before this account is locked." : "";
        return failedLogin("Incorrect verification code. Failed attempt " + attempt + " of " + MAX_MFA_ATTEMPTS + "." + suffix);
    }

    private AuthDtos.LoginResponse thresholdLockLoginResponse(
            String prefix, UserEntity user, boolean isAdmin, String contact, String ticketId) {
        String accountLabel = isAdmin ? "Administrator account" : "account";
        if (isAdmin && !isSuperAdminUser(user) && !canSelfResetPassword(user)) {
            String reason = isResetToday(user.getLastPasswordResetUtc())
                    ? "Daily password reset limit reached."
                    : "No registered email address is available for self-service recovery.";
            return new AuthDtos.LoginResponse(false, null,
                    prefix + "Your " + accountLabel + " has been locked. Self-service reset is unavailable ("
                    + reason + ") — please contact " + contact + " to unlock your account.",
                    null, null, false, null, null, ticketId,
                    null, null, null, null, null, null, null, null, null, null, safeSignLockStatus(user));
        }
        String recoveryNote = isAdmin && !isSuperAdminUser(user)
                ? "Use Forgot Password to reset it once today (1 attempt — failing once will permanently lock your ID and notify Super Admin), or contact Super Admin."
                : "You may reset it once today via Forgot Password, or contact " + contact + ".";
        return new AuthDtos.LoginResponse(false, null,
                prefix + "Your " + accountLabel + " has been locked. " + recoveryNote,
                null, null, false, null, null, ticketId,
                null, null, null, null, null, null, null, null, null, null, safeSignLockStatus(user));
    }

    private AuthDtos.OperationResponse permanentLockResetResponse(String prefix, String contact, String ticketId) {
        String note = hasText(ticketId)
                ? " " + contact + " has been notified (Ticket #" + ticketId + ") to unlock or reset your account."
                : " Only " + contact + " can unlock or reset your account.";
        return new AuthDtos.OperationResponse(false, prefix + note, ticketId);
    }

    private AuthDtos.LoginResponse lockedLoginResponse(UserEntity user) {
        String ticketId = isEscalatedLockReason(user.getLockReason()) ? findActiveIncidentTicketId(user.getId()) : null;
        return new AuthDtos.LoginResponse(false, null, lockMessage(user), null, null, false, null, null, ticketId,
                null, null, null, null, null, null, null, null, null, null, safeSignLockStatus(user));
    }

    private String applyRecoverableOrPermanentThresholdLock(UserEntity user, String lockReason, String detail, String clientIp) {
        // Support/incident tickets (SEC-XXXXXX) are raised strictly on Forgot Password / Reset failures (wrong OTP or TOTP), never at login.
        lockAccount(user, lockReason, detail);
        return null;
    }

    private String escalateOrReusePermanentTicket(UserEntity user, String detail, String clientIp) {
        if (LOCK_PERMANENT.equals(user.getLockReason())) {
            return findActiveIncidentTicketId(user.getId());
        }
        return escalatePermanentLock(user, detail, clientIp);
    }

    private void lockAccount(UserEntity user, String reason, String detail) {
        user.setLocked(true);
        user.setLockReason(reason);
        tokens.revokeUser(user.getId());
        audit(user.getId(), "ACCOUNT_AUTO_LOCKED", detail, "SYSTEM");
    }

    private String escalatePermanentLock(UserEntity user, String detail, String clientIp) {
        lockAccount(user, LOCK_PERMANENT, detail);
        if (isAdminUser(user) && !isSuperAdminUser(user) && securityIncidentNotifier != null) {
            return securityIncidentNotifier.notifyAccountLockedAsync(user, LOCK_PERMANENT, detail, clientIp);
        }
        return null;
    }

    private boolean canSelfResetPassword(UserEntity user) {
        return user != null
                && !isResetToday(user.getLastPasswordResetUtc())
                && hasText(user.getEmail());
    }

    private static boolean isEscalatedLockReason(String lockReason) {
        return LOCK_PERMANENT.equals(lockReason) || LOCK_ADMIN.equals(lockReason);
    }

    private String findActiveIncidentTicketId(int userId) {
        return runOptionalIsolated(() -> {
            var rows = db.queryForList(
                    "SELECT ticket_id FROM emergency_security_action " +
                    "WHERE user_id = ? AND used = FALSE AND expires_at > CURRENT_TIMESTAMP " +
                    "ORDER BY id DESC LIMIT 1",
                    userId
            );
            if (!rows.isEmpty() && rows.get(0).get("ticket_id") != null) {
                String ticket = String.valueOf(rows.get(0).get("ticket_id")).trim();
                return ticket.isEmpty() ? null : ticket;
            }
            return null;
        }, null);
    }

    private static String cleanClientIp(String sourceAddress) {
        if (sourceAddress == null) return null;
        String trimmed = sourceAddress.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    public java.util.Map<String, Object> getAccountStatus(String identity) {
        if (identity == null || identity.isBlank()) {
            return java.util.Map.of("exists", false, "locked", false);
        }
        var userOpt = users.findActiveByIdentityIncludingLocked(identity.trim());
        if (userOpt.isEmpty()) {
            return java.util.Map.of("exists", false, "locked", false);
        }
        UserEntity u = userOpt.get();
        String activeTicketId = "";
        if (u.isLocked() && isEscalatedLockReason(u.getLockReason())) {
            String found = findActiveIncidentTicketId(u.getId());
            if (found != null) activeTicketId = found;
        }
        return java.util.Map.of(
                "exists", true,
                "locked", u.isLocked(),
                "lockReason", u.getLockReason() == null ? "NONE" : u.getLockReason(),
                "username", u.getUsername(),
                "lastPasswordResetUtc", u.getLastPasswordResetUtc() == null ? "" : u.getLastPasswordResetUtc(),
                "ticketId", activeTicketId,
                "forcePasswordChange", u.isForcePasswordChange()
        );
    }

    private String lockMessage(UserEntity user) {
        boolean isAdmin = isAdminUser(user);
        String contact = isAdmin ? "Super Admin" : "an Administrator";
        String recoverableNote = isAdmin && !isSuperAdminUser(user)
                ? "Use Forgot Password (1 attempt — failing once permanently locks your ID and alerts Super Admin) or contact Super Admin."
                : "Use Forgot Password or contact " + contact + ".";
        return switch (user.getLockReason()) {
            case LOCK_FAILED_PASSWORD -> "This account is locked after 3 incorrect password attempts. " + recoverableNote;
            case LOCK_FAILED_MFA -> "This account is locked after 3 incorrect verification-code attempts. " + recoverableNote;
            case LOCK_ADMIN -> "This account is locked by an administrator. Contact " + contact + ".";
            case LOCK_PERMANENT -> "This account has been permanently locked due to failed security verification. Contact " + contact + ".";
            default -> "This account is locked. Contact " + contact + ".";
        };
    }

    private String passwordError(String value) {
        if (value == null || value.length() < 8) return "Password must contain at least 8 characters";
        if (!value.matches(".*[A-Za-z].*") || !value.matches(".*[0-9].*")) return "Password must contain a letter and a number";
        return null;
    }

    private String publicRegistrationError(String username, String fullName, String email, String phone, String role) {
        if (username == null || username.isBlank()) return "Username is required";
        if (fullName == null || fullName.isBlank()) return "Full name is required";
        if (email == null || !email.trim().matches("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$"))
            return "A valid email address is required";
        if (phone == null || phone.isBlank()) return "Phone number is required";
        String phoneDigits = phone.replaceAll("[^0-9]", "");
        if (phoneDigits.length() < 10 || phoneDigits.length() > 15) return "Enter a valid 10-digit mobile number";
        String normalizedRole = normalizeRole(role);
        RoleMasterService.RoleDefinition registrationRole;
        try { registrationRole = roleMaster.selfRegistrationRole(); }
        catch (IllegalStateException unavailable) { return "Public registration is not available because no active non-Admin registration role is configured"; }
        if (!registrationRole.code().equalsIgnoreCase(normalizedRole))
            return "Public registration is restricted to the active " + registrationRole.displayName() + " role";
        return null;
    }

    private String registrationBinding(String username, String email, String role, boolean mfaEnabled) {
        return username.toLowerCase(Locale.ROOT) + "\u0000" + email.toLowerCase(Locale.ROOT) + "\u0000" + role
                + "\u0000" + mfaEnabled;
    }

    private String loginMfaBinding(UserEntity user) {
        return "LOGIN_MFA\u0000" + user.getId() + "\u0000"
                + (user.getEmail() == null ? "" : user.getEmail().trim().toLowerCase(Locale.ROOT));
    }

    private String mfaRecoveryBinding(UserEntity user, String loginChallengeId) {
        return "MFA_RECOVERY\u0000" + user.getId() + "\u0000"
                + (user.getEmail() == null ? "" : user.getEmail().trim().toLowerCase(Locale.ROOT))
                + "\u0000" + (loginChallengeId == null ? "" : loginChallengeId.trim());
    }

    private String maskEmail(String email) {
        if (email == null || email.isBlank()) return "registered email";
        String value = email.trim();
        int at = value.indexOf('@');
        if (at <= 0) return "registered email";
        String local = value.substring(0, at);
        String masked = local.length() <= 1 ? "*" : local.substring(0, 1) + "***";
        return masked + value.substring(at);
    }

    private void audit(Integer userId, String action, String detail, String actor) {
        if (userId == null) return;
        runOptionalIsolated(() -> {
            db.update("INSERT INTO activity_log(entity_type,entity_id,action,detail,created_by,created_at) "
                            + "VALUES('USER',?,?,?,?,?)", userId, action, detail,
                    actor == null || actor.isBlank() ? "SYSTEM" : actor, BusinessClock.nowUtcText());
            return null;
        }, null);
    }

    private java.util.Map<String,Object> pendingRegistration(String identity){
        if(identity==null||identity.isBlank())return null;
        cleanupExpiredRegistrations();
        String digits = identity.replaceAll("[^0-9]", "");
        var rows=db.queryForList("""
                SELECT id,username,COALESCE(full_name,'') full_name,email,phone,COALESCE(requested_role,'') requested_role,password_hash,status,COALESCE(rejection_reason,'') rejection_reason,COALESCE(CAST(requested_at AS TEXT),'') requested_at_txt,COALESCE(CAST(reviewed_at AS TEXT),'') reviewed_at_txt
                FROM registration_request
                WHERE (LOWER(username)=LOWER(?) OR LOWER(email)=LOWER(?) OR phone=? OR phone=?)
                  AND (status IN ('PENDING_ADMIN_APPROVAL','REJECTED')
                       OR (status='MFA_ENROLLMENT_PENDING' AND expires_at>CURRENT_TIMESTAMP))
                ORDER BY id DESC LIMIT 1
                """,identity,identity,identity,digits.isEmpty()?identity:digits);
        return rows.isEmpty()?null:rows.getFirst();
    }
    private boolean openRegistrationExists(String field,String value){
        if(!"username".equals(field)&&!"email".equals(field)&&!"phone".equals(field))throw new IllegalArgumentException("Invalid registration field");
        cleanupExpiredRegistrations();
        String sql = "phone".equals(field)
                ? "SELECT COUNT(*) FROM registration_request WHERE phone=? AND (status='PENDING_ADMIN_APPROVAL' OR (status='MFA_ENROLLMENT_PENDING' AND expires_at>CURRENT_TIMESTAMP))"
                : "SELECT COUNT(*) FROM registration_request WHERE LOWER("+field+")=LOWER(?) AND (status='PENDING_ADMIN_APPROVAL' OR (status='MFA_ENROLLMENT_PENDING' AND expires_at>CURRENT_TIMESTAMP))";
        Long count=db.queryForObject(sql,Long.class,value.trim());
        return count!=null&&count>0;
    }
    private void auditRegistration(Long id,String action,String detail,String actor){
        try{db.update("INSERT INTO activity_log(entity_type,entity_id,action,detail,created_by,created_at) VALUES('REGISTRATION',?,?,?,?,?)",id,action,detail,actor==null||actor.isBlank()?"SYSTEM":actor,BusinessClock.nowUtcText());}catch (RuntimeException ignored) { java.lang.System.getLogger("org.example").log(java.lang.System.Logger.Level.DEBUG, "Suppressed exception: " + ignored.getMessage(), ignored); }
    }

    private void cleanupExpiredRegistrations() {
        db.update("""
                UPDATE registration_request
                SET status='EXPIRED',row_version=row_version+1
                WHERE status='MFA_ENROLLMENT_PENDING'
                  AND expires_at IS NOT NULL AND expires_at<=CURRENT_TIMESTAMP
                """);
    }

    private void sendAuthenticatorEnrollment(String email, String username, TotpService.Setup setup) {
        String company = mail.companyName();
        String safeUser = (username == null || username.isBlank()) ? (email == null ? "" : email) : username;
        var templates = org.example.server.communication.ServerNotificationTemplateService.forJdbc(db);
        byte[] qrBytes = org.example.server.communication.ServerNotificationTemplateService.generateQrPngBytes(setup.provisioningUri(), 220);

        java.util.List<String> sections = new java.util.ArrayList<>();
        if (qrBytes != null && qrBytes.length > 0) {
            sections.add(org.example.shared.communication.TokenTemplateEngine.inlineImageCardHtml(
                    "Step 1: Scan QR Code in Authenticator App",
                    "Open Google Authenticator, Microsoft Authenticator, or 1Password and scan this QR code.",
                    "cid:mfaQr",
                    200,
                    200
            ));
        }
        sections.add(org.example.shared.communication.TokenTemplateEngine.calloutBoxHtml(
                qrBytes != null && qrBytes.length > 0 ? "STEP 2: OR ENTER MANUAL SETUP KEY" : "MANUAL AUTHENTICATOR SETUP KEY",
                setup.manualSecret(),
                "Account: " + safeUser + "  •  Time-based TOTP (6 digits / 30s)",
                "#0f172a",
                "#f8fafc",
                "#0f172a"
        ));
        sections.add(org.example.shared.communication.TokenTemplateEngine.keyValueSectionHtml(
                "Authenticator Setup Parameters",
                "#0369a1",
                java.util.List.of(
                        new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Account Username", safeUser, false),
                        new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Registered Email", email == null ? "-" : email, false),
                        new org.example.shared.communication.TokenTemplateEngine.KeyValueRow("Protocol", "Time-Based OTP (TOTP / 30s)", false, "#0369a1", "#e0f2fe")
                )
        ));

        var rendered = templates.renderRichEmail(
                "mfa_enrollment",
                java.util.Map.of(
                        "CompanyName", company,
                        "AppName", company + " ERP",
                        "Username", safeUser,
                        "ManualSecret", setup.manualSecret(),
                        "ProvisioningUri", setup.provisioningUri()
                ),
                new org.example.server.communication.ServerNotificationTemplateService.RichCardStyle(
                        "#0f172a", "#0369a1",
                        company + " MFA SECURITY",
                        "ENROLLMENT REQUIRED",
                        "#0369a1",
                        company + " Authenticator Enrollment",
                        "Two-Factor Authentication Setup Guide",
                        "Complete your " + company + " Authenticator enrollment (QR Code + Manual Key inside).",
                        java.util.List.of(
                                new org.example.shared.communication.TokenTemplateEngine.MetaColumn("ACCOUNT", safeUser),
                                new org.example.shared.communication.TokenTemplateEngine.MetaColumn("METHOD", "TOTP (6-Digit)")
                        ),
                        sections,
                        java.util.List.of(),
                        "MFA Enrollment Advisory • " + company,
                        templates.companySupportEmail().isBlank() ? null : "Support: " + templates.companySupportEmail()
                )
        );
        if (qrBytes != null && qrBytes.length > 0) {
            mail.sendBusinessWithInlineImages(
                    email,
                    rendered.subject(),
                    rendered.body(),
                    java.util.List.of(),
                    java.util.List.of(new SmtpMailService.InlineAttachment("mfaQr", "mfa-qr.png", "image/png", qrBytes))
            );
        } else {
            mail.sendBusiness(email, rendered.subject(), rendered.body(), java.util.List.of());
        }
    }

    private boolean loginBlocked(String source, String identity) {
        cleanupLoginThrottle();
        return throttleBlocked("IP|" + source) || throttleBlocked("PAIR|" + source + "|" + normalizeThrottleIdentity(identity));
    }

    private boolean throttleBlocked(String key) {
        Long count = db.queryForObject(
                "SELECT COUNT(*) FROM login_throttle WHERE throttle_key=? AND blocked_until>CURRENT_TIMESTAMP",
                Long.class, key);
        return count != null && count > 0;
    }

    private void recordLoginFailure(String source, String identity) {
        recordThrottle("IP|" + source, 20);
        if (identity != null && !identity.isBlank())
            recordThrottle("PAIR|" + source + "|" + normalizeThrottleIdentity(identity), 5);
    }

    private void recordThrottle(String key, int threshold) {
        db.update("""
                INSERT INTO login_throttle(throttle_key,window_started,attempts,blocked_until,updated_at)
                VALUES(?,CURRENT_TIMESTAMP,1,NULL,CURRENT_TIMESTAMP)
                ON CONFLICT(throttle_key) DO UPDATE SET
                    attempts=CASE
                        WHEN login_throttle.window_started < CURRENT_TIMESTAMP - INTERVAL '10 minutes' THEN 1
                        ELSE login_throttle.attempts+1 END,
                    window_started=CASE
                        WHEN login_throttle.window_started < CURRENT_TIMESTAMP - INTERVAL '10 minutes' THEN CURRENT_TIMESTAMP
                        ELSE login_throttle.window_started END,
                    blocked_until=CASE
                        WHEN (CASE WHEN login_throttle.window_started < CURRENT_TIMESTAMP - INTERVAL '10 minutes'
                                   THEN 1 ELSE login_throttle.attempts+1 END) >= ?
                            THEN CURRENT_TIMESTAMP + INTERVAL '15 minutes'
                        WHEN login_throttle.blocked_until>CURRENT_TIMESTAMP THEN login_throttle.blocked_until
                        ELSE NULL END,
                    updated_at=CURRENT_TIMESTAMP
                """, key, threshold);
    }

    private void clearLoginThrottle(String source, String identity) {
        if (identity != null && !identity.isBlank())
            db.update("DELETE FROM login_throttle WHERE throttle_key=?", "PAIR|" + source + "|" + normalizeThrottleIdentity(identity));
    }

    private void cleanupLoginThrottle() {
        db.update("DELETE FROM login_throttle WHERE updated_at<CURRENT_TIMESTAMP - INTERVAL '2 days'");
    }

    private static String normalizeLoginSource(String source) {
        String value = source == null ? "" : source.trim().toLowerCase(Locale.ROOT);
        if (value.isBlank()) value = "unknown";
        value = value.replaceAll("[^a-z0-9:._-]", "_");
        return value.length() <= 120 ? value : value.substring(0,120);
    }

    private static String clean(String value) {
        return value == null ? null : value.trim();
    }

    private static String normalizeThrottleIdentity(String identity) {
        String value = identity == null ? "" : identity.trim().toLowerCase(Locale.ROOT);
        return value.length() <= 240 ? value : value.substring(0,240);
    }

    private boolean enrollmentPending(int userId) {
        Long count=db.queryForObject("SELECT COUNT(*) FROM auth_totp_enrollment_pending WHERE user_id=?",Long.class,userId);
        return count!=null&&count>0;
    }

    private void markEnrollmentPending(int userId) {
        db.update("INSERT INTO auth_totp_enrollment_pending(user_id,created_at) VALUES(?,CURRENT_TIMESTAMP) " +
                "ON CONFLICT(user_id) DO UPDATE SET created_at=CURRENT_TIMESTAMP",userId);
    }

    private void clearEnrollmentPending(int userId) {
        db.update("DELETE FROM auth_totp_enrollment_pending WHERE user_id=?",userId);
    }

    private String normalizeRole(String role) {
        return role == null ? "" : role.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
    }

    private boolean requiresMfa(UserEntity user, String role) {
        String r = normalizeRole(role);
        if ("SUPER_ADMIN".equals(r) || (user != null && "superadmin".equalsIgnoreCase(user.getUsername()))) {
            return isSuperAdminMfaEnabled();
        }
        String policy = mfaPolicy();
        if ("DISABLED".equals(policy)) return false;
        if ("REQUIRED".equals(policy)) return true;
        if ("ADMIN".equals(r)) return false;
        return user != null && user.isMfaEnabled();
    }

    private boolean mfaForRequestedUser(String role, boolean requested) {
        String r = normalizeRole(role);
        if ("SUPER_ADMIN".equals(r)) {
            return isSuperAdminMfaEnabled();
        }
        String policy = mfaPolicy();
        if ("DISABLED".equals(policy)) return false;
        if ("REQUIRED".equals(policy)) return true;
        if ("ADMIN".equals(r)) return false;
        return requested;
    }

    public boolean isSuperAdminMfaEnabled() {
        try {
            String value = db.queryForObject("SELECT setting_value FROM application_setting WHERE setting_key='security.superadmin.mfa.enabled'", String.class);
            if (value == null) return false;
            String normalized = value.trim().toUpperCase(Locale.ROOT);
            return "YES".equals(normalized) || "TRUE".equals(normalized) || "1".equals(normalized);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private String mfaPolicy() {
        String value = db.queryForObject("SELECT setting_value FROM application_setting WHERE setting_key='security.auth.mfa.policy'", String.class);
        String normalized = value == null ? "REQUIRED" : value.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        return switch (normalized) { case "ADMIN_CONTROLLED", "DISABLED" -> normalized; default -> "REQUIRED"; };
    }

    private boolean passwordMatches(String raw, String stored) {
        return isBcrypt(stored) && passwords.matches(raw, stored);
    }

    private boolean isBcrypt(String value) {
        return value != null && (value.startsWith("$2a$") || value.startsWith("$2b$") || value.startsWith("$2y$"));
    }

    public boolean isAuthorizedAccountStatusQuery(String identity, String statusToken, String ticketId) {
        var ctx = org.springframework.security.core.context.SecurityContextHolder.getContext();
        var auth = ctx == null ? null : ctx.getAuthentication();
        if (auth != null && auth.isAuthenticated()
                && !(auth instanceof org.springframework.security.authentication.AnonymousAuthenticationToken)
                && auth.getAuthorities().stream().anyMatch(a ->
                        "ROLE_ADMIN".equalsIgnoreCase(a.getAuthority()) || "ROLE_SUPER_ADMIN".equalsIgnoreCase(a.getAuthority()))) {
            return true;
        }
        if (identity == null || identity.isBlank()) return false;
        var userOpt = users.findActiveByIdentityIncludingLocked(identity.trim());
        if (userOpt.isEmpty()) return false;
        UserEntity u = userOpt.get();
        if (tokens != null && statusToken != null && !statusToken.isBlank()) {
            try {
                if (tokens.verifyPurposeSignature("LOCK_STATUS", u.getId() + "|" + u.getUsername(), statusToken.trim())) {
                    return true;
                }
            } catch (Exception ignored) {}
        }
        if (ticketId != null && !ticketId.isBlank() && isEscalatedLockReason(u.getLockReason())) {
            String activeTicket = findActiveIncidentTicketId(u.getId());
            return activeTicket != null && activeTicket.equalsIgnoreCase(ticketId.trim());
        }
        return false;
    }

    private String safeSignLockStatus(UserEntity user) {
        if (tokens == null || user == null || user.getId() == null) return null;
        try {
            return tokens.signPurposePayload("LOCK_STATUS", user.getId() + "|" + user.getUsername());
        } catch (Exception ignored) {
            return null;
        }
    }

    private AuthDtos.UserPayload payload(UserEntity user) {
        return new AuthDtos.UserPayload(user.getId(), user.getUsername(), user.getFullName(), user.getRoleName(),
                user.getRoleId(), user.getEmail(), user.getPhone(), user.isActive(), user.getDepartment(), user.getBranch(),
                user.getAccessLevel(), user.isLocked(), requiresMfa(user, user.getRoleName()), user.isForcePasswordChange(),
                user.getAvatarData() == null ? "" : user.getAvatarData());
    }
}

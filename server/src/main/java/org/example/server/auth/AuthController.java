package org.example.server.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.example.server.security.EndpointRateLimiter;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.List;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private static final long RATE_WINDOW_MS = 60_000L;
    private final AuthService auth;
    private final org.example.server.security.PermissionAuthorityService permissions;
    public AuthController(AuthService auth, org.example.server.security.PermissionAuthorityService permissions) {
        this.auth = auth; this.permissions = permissions;
    }

    @GetMapping("/health")
    public Map<String, Object> health() { return Map.of("status", "UP"); }

    public ResponseEntity<Map<String, Object>> getAccountStatus(String identity) {
        return getAccountStatus(identity, null, null, null);
    }

    @GetMapping("/account-status")
    public ResponseEntity<Map<String, Object>> getAccountStatus(
            @RequestParam("identity") String identity,
            @RequestParam(value = "token", required = false) String statusToken,
            @RequestParam(value = "ticket", required = false) String ticketId,
            HttpServletRequest httpRequest) {
        if (!EndpointRateLimiter.allow("auth.account-status", httpRequest, 25, RATE_WINDOW_MS)) {
            return ResponseEntity.status(429).body(Map.of(
                    "exists", false, "locked", false, "lockReason", "RATE_LIMITED"));
        }
        if (!auth.isAuthorizedAccountStatusQuery(identity, statusToken, ticketId)) {
            return ResponseEntity.ok(Map.of(
                    "exists", false,
                    "locked", false,
                    "lockReason", "NONE",
                    "username", "",
                    "lastPasswordResetUtc", "",
                    "ticketId", "",
                    "forcePasswordChange", false
            ));
        }
        return ResponseEntity.ok(auth.getAccountStatus(identity));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthDtos.LoginResponse> login(@RequestBody AuthDtos.LoginRequest request, HttpServletRequest httpRequest) {
        String clientIp = httpRequest == null ? "" : httpRequest.getRemoteAddr();
        String machineId = httpRequest == null ? null : httpRequest.getHeader("X-Machine-Id");
        AuthDtos.LoginResponse result = auth.login(request, clientIp, machineId);
        if (result == null || !result.success()) {
            if (result != null && result.message() != null && result.message().contains("Access Blocked")) {
                return ResponseEntity.status(403).body(result);
            }
            return ResponseEntity.status(401).body(result);
        }
        return ResponseEntity.ok(result);
    }

    @PostMapping("/login/mfa/complete")
    public ResponseEntity<AuthDtos.LoginResponse> completeLoginMfa(
            @RequestBody AuthDtos.LoginMfaCompleteRequest request, HttpServletRequest httpRequest) {
        String clientIp = httpRequest == null ? "" : httpRequest.getRemoteAddr();
        AuthDtos.LoginResponse result = auth.completeLoginMfa(request, clientIp);
        return result.success() ? ResponseEntity.ok(result) : ResponseEntity.status(401).body(result);
    }

    @PostMapping("/login/mfa/resend")
    public ResponseEntity<AuthDtos.LoginMfaChallengeResponse> resendLoginMfa(
            @RequestBody AuthDtos.LoginMfaResendRequest request) {
        return ResponseEntity.ok(auth.resendLoginMfa(request));
    }

    @PostMapping("/login/mfa/enrollment")
    public ResponseEntity<AuthDtos.LoginMfaEnrollmentResponse> loginMfaEnrollment(
            @RequestBody AuthDtos.LoginMfaEnrollmentRequest request) {
        return ResponseEntity.ok(auth.loginMfaEnrollment(request));
    }

    @PostMapping("/login/mfa/recovery/request")
    public ResponseEntity<AuthDtos.LoginMfaChallengeResponse> requestLoginMfaRecovery(
            @RequestBody AuthDtos.LoginMfaRecoveryRequest request) {
        return ResponseEntity.ok(auth.requestLoginMfaRecovery(request));
    }

    @PostMapping("/login/mfa/recovery/complete")
    public ResponseEntity<AuthDtos.LoginMfaEnrollmentResponse> completeLoginMfaRecovery(
            @RequestBody AuthDtos.LoginMfaRecoveryCompleteRequest request) {
        return ResponseEntity.ok(auth.completeLoginMfaRecovery(request));
    }

    @PostMapping("/login-complete")
    public AuthDtos.OperationResponse loginComplete(@RequestBody AuthDtos.UserIdRequest request,
                                                     @AuthenticationPrincipal org.example.server.security.AuthenticatedUser current) {
        return auth.completeLogin(request, current);
    }

    @PostMapping("/password")
    public ResponseEntity<AuthDtos.ChangePasswordResponse> password(@RequestBody AuthDtos.ChangePasswordRequest request,
                                                                    @AuthenticationPrincipal org.example.server.security.AuthenticatedUser current) {
        AuthDtos.ChangePasswordResponse result = auth.changePassword(request, current);
        return result.success() ? ResponseEntity.ok(result) : ResponseEntity.badRequest().body(result);
    }

    @GetMapping("/login-roles")
    public List<AuthDtos.RoleOption> loginRoles() { return auth.loginRoles(); }

    @GetMapping("/registration-roles")
    public List<AuthDtos.RoleOption> registrationRoles() { return auth.registrationRoles(); }

    @GetMapping("/registration/resolve-company")
    public AuthDtos.CompanyResolutionResponse resolveRegistrationCompany(
            @RequestParam(value = "code", required = false) String code) {
        return auth.resolveRegistrationCompany(code);
    }

    @PostMapping("/register")
    public ResponseEntity<AuthDtos.OperationResponse> register(@RequestBody AuthDtos.RegisterRequest request) {
        AuthDtos.OperationResponse result = auth.register(request);
        return result.success() ? ResponseEntity.ok(result) : ResponseEntity.badRequest().body(result);
    }

    @GetMapping("/registration/captcha")
    public ResponseEntity<AuthDtos.CaptchaResponse> registrationCaptcha(HttpServletRequest httpRequest) {
        if (!EndpointRateLimiter.allow("auth.captcha", httpRequest, 30, RATE_WINDOW_MS)) {
            return ResponseEntity.status(429).build();
        }
        return ResponseEntity.ok(auth.registrationCaptcha());
    }

    @GetMapping("/password-reset/captcha")
    public ResponseEntity<AuthDtos.CaptchaResponse> passwordResetCaptcha(HttpServletRequest httpRequest) {
        return registrationCaptcha(httpRequest);
    }

    @GetMapping("/captcha")
    public ResponseEntity<AuthDtos.CaptchaResponse> captcha(HttpServletRequest httpRequest) {
        return registrationCaptcha(httpRequest);
    }

    @PostMapping("/registration/request")
    public ResponseEntity<AuthDtos.ChallengeResponse> requestRegistrationOtp(
            @RequestBody AuthDtos.RegistrationOtpRequest request, HttpServletRequest httpRequest) {
        if (!EndpointRateLimiter.allow("auth.reg-otp", httpRequest, 12, RATE_WINDOW_MS)) {
            return ResponseEntity.status(429).body(new AuthDtos.ChallengeResponse(false, null, "Too many requests. Wait a minute before trying again."));
        }
        AuthDtos.ChallengeResponse result=auth.requestRegistrationOtp(request);
        return result.success()?ResponseEntity.ok(result):ResponseEntity.badRequest().body(result);
    }

    @PostMapping("/registration/email/verify")
    public ResponseEntity<AuthDtos.RegistrationMfaSetupResponse> verifyRegistrationEmail(
            @RequestBody AuthDtos.RegistrationEmailVerifyRequest request, HttpServletRequest httpRequest) {
        String machineId = httpRequest == null ? null : httpRequest.getHeader("X-Machine-Id");
        return ResponseEntity.ok(auth.verifyRegistrationEmail(request, machineId));
    }

    @PostMapping("/registration/mfa/complete")
    public ResponseEntity<AuthDtos.OperationResponse> completeRegistrationMfa(@RequestBody AuthDtos.RegistrationMfaCompleteRequest request) {
        AuthDtos.OperationResponse result=auth.completeRegistrationMfa(request);
        return result.success()?ResponseEntity.ok(result):ResponseEntity.badRequest().body(result);
    }

    public ResponseEntity<AuthDtos.RegistrationStatusResponse> registrationStatus(long registrationId, String token) {
        return registrationStatus(registrationId, token, null);
    }

    @GetMapping("/registration/status")
    public ResponseEntity<AuthDtos.RegistrationStatusResponse> registrationStatus(
            @RequestParam("registrationId") long registrationId,
            @RequestParam("token") String token,
            HttpServletRequest httpRequest) {
        if (!EndpointRateLimiter.allow("auth.reg-status", httpRequest, 45, RATE_WINDOW_MS)) {
            return ResponseEntity.status(429).build();
        }
        var result = auth.getRegistrationStatus(registrationId, token);
        return result.found()
                ? ResponseEntity.ok(result)
                : ResponseEntity.status(403).body(result);
    }

    @PostMapping("/password-reset/request")
    public ResponseEntity<AuthDtos.ChallengeResponse> requestPasswordReset(
            @RequestBody AuthDtos.PasswordResetOtpRequest request, HttpServletRequest httpRequest) {
        if (!EndpointRateLimiter.allow("auth.pwd-reset-otp", httpRequest, 12, RATE_WINDOW_MS)) {
            return ResponseEntity.status(429).body(new AuthDtos.ChallengeResponse(false, null, "Too many reset requests. Wait a minute before trying again."));
        }
        AuthDtos.ChallengeResponse result = auth.requestPasswordReset(request);
        return result.success() ? ResponseEntity.ok(result) : ResponseEntity.badRequest().body(result);
    }

    @PostMapping("/password-reset/complete")
    public ResponseEntity<AuthDtos.OperationResponse> completePasswordReset(
            @RequestBody AuthDtos.PasswordResetCompleteRequest request, HttpServletRequest httpRequest) {
        String clientIp = httpRequest == null ? "" : httpRequest.getRemoteAddr();
        AuthDtos.OperationResponse result = auth.completePasswordReset(request, clientIp);
        return result.success() ? ResponseEntity.ok(result) : ResponseEntity.badRequest().body(result);
    }

    @PostMapping("/logout")
    public AuthDtos.OperationResponse logout(@RequestHeader(value = "Authorization", required = false) String authorization,
                                             @RequestHeader(value = "X-DSE-Logout-Reason", required = false) String reason,
                                             @AuthenticationPrincipal org.example.server.security.AuthenticatedUser current) {
        String token = authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7)
                ? authorization.substring(7).trim() : null;
        auth.logout(token, current, reason);
        return new AuthDtos.OperationResponse(true, "Signed out");
    }
    @PostMapping("/session/extend")
    public AuthDtos.SessionExtendResponse extendSession(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @AuthenticationPrincipal org.example.server.security.AuthenticatedUser current) {
        String token = authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7)
                ? authorization.substring(7).trim() : null;
        if (token == null || token.isBlank()) throw new SecurityException("Authentication required");
        return auth.extendSession(token, current);
    }

    @GetMapping("/session")
    public AuthDtos.OperationResponse session(
            @AuthenticationPrincipal org.example.server.security.AuthenticatedUser current) {
        if (current == null) throw new SecurityException("Authentication required");
        return new AuthDtos.OperationResponse(true, "Authenticated as " + current.username());
    }

    @GetMapping("/effective-permissions")
    public List<AuthDtos.EffectivePermission> effectivePermissions(
            @AuthenticationPrincipal org.example.server.security.AuthenticatedUser current) {
        if (current == null) throw new SecurityException("Authentication required");
        return permissions.effectivePermissions(current.role()).stream()
                .map(p -> new AuthDtos.EffectivePermission(p.module(), p.action(), p.description()))
                .toList();
    }

}

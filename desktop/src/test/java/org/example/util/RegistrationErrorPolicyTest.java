package org.example.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RegistrationErrorPolicyTest {
    @Test
    void smtpAuthenticationFailureDoesNotLeakProviderMessageOrResetCaptcha() {
        var failure = new IllegalStateException("535 5.7.8 Username and Password not accepted. BadCredentials");
        assertEquals("Verification email is temporarily unavailable. Please contact your administrator or try again later.",
                RegistrationErrorPolicy.userMessage(failure));
        assertFalse(RegistrationErrorPolicy.isCaptchaFailure(failure));
    }

    @Test
    void captchaFailureRemainsIdentifiableForRefresh() {
        var failure = new IllegalArgumentException("CAPTCHA verification failed. Refresh it and try again.");
        assertTrue(RegistrationErrorPolicy.isCaptchaFailure(failure));
        assertTrue(RegistrationErrorPolicy.userMessage(failure).contains("CAPTCHA"));
    }

    @Test
    void http409ReloadTipAppliesOnlyToConcurrentEdits() {
        String businessConflict = org.example.api.ApiRuntime.userMessage(
                "ClientRegistry", 409,
                "{\"status\":409,\"code\":\"BUSINESS_CONFLICT\",\"message\":\"JASVI_LICENSE_PRIVATE_KEY is not configured.\"}");
        assertEquals("JASVI_LICENSE_PRIVATE_KEY is not configured.", businessConflict);
        assertFalse(businessConflict.contains("Reload the record"));

        String concurrentEdit = org.example.api.ApiRuntime.userMessage(
                "ClientRegistry", 409,
                "{\"status\":409,\"code\":\"CONCURRENT_EDIT\",\"message\":\"This record was changed by another user.\"}");
        assertTrue(concurrentEdit.contains("Tip: Reload the record to view current edits."));
    }
}

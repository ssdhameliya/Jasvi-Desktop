package org.example.shared;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Generates and validates tamper-proof HMAC-SHA256 tokens for public
 * invoice and payment live status verification links.
 */
public final class PaymentStatusTokenService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final byte[] EPHEMERAL_SESSION_SALT = generateEphemeralSalt();

    private PaymentStatusTokenService() {}

    private static byte[] generateEphemeralSalt() {
        byte[] bytes = new byte[32];
        new java.security.SecureRandom().nextBytes(bytes);
        return bytes;
    }

    /**
     * Computes a deterministic 32-character hexadecimal verification token
     * for a specific invoice number and total amount using the provided secret.
     */
    public static String generateToken(String invoiceNo, double totalAmount, String secret) {
        byte[] keyBytes = (secret != null && !secret.isBlank())
                ? secret.trim().getBytes(StandardCharsets.UTF_8)
                : EPHEMERAL_SESSION_SALT;
        return generateWithKey(invoiceNo, totalAmount, keyBytes);
    }

    /**
     * Ephemeral per-JVM token helper for offline unit-test URL formatting only.
     * Production links must always be minted with the server-owned installation secret.
     */
    public static String generateToken(String invoiceNo, double totalAmount) {
        return generateWithKey(invoiceNo, totalAmount, EPHEMERAL_SESSION_SALT);
    }

    private static String generateWithKey(String invoiceNo, double totalAmount, byte[] keyBytes) {
        String cleanNo = invoiceNo == null ? "" : invoiceNo.trim().toUpperCase(java.util.Locale.ROOT);
        String payload = cleanNo + "|" + String.format(java.util.Locale.ROOT, "%.2f", totalAmount);
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(keyBytes, HMAC_ALGORITHM));
            byte[] hash = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 32);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to calculate payment status HMAC token", e);
        }
    }

    /**
     * Verifies that the provided token matches the expected HMAC token in constant time.
     */
    public static boolean verifyToken(String invoiceNo, double totalAmount, String providedToken, String secret) {
        if (providedToken == null || providedToken.isBlank() || secret == null || secret.isBlank()) return false;
        String expected = generateToken(invoiceNo, totalAmount, secret);
        return MessageDigest.isEqual(
                expected.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.UTF_8),
                providedToken.trim().toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.UTF_8)
        );
    }

    /** Ephemeral per-JVM verification helper matching the 2-arg offline generator. */
    public static boolean verifyToken(String invoiceNo, double totalAmount, String providedToken) {
        if (providedToken == null || providedToken.isBlank()) return false;
        String expected = generateToken(invoiceNo, totalAmount);
        return MessageDigest.isEqual(
                expected.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.UTF_8),
                providedToken.trim().toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.UTF_8)
        );
    }
}

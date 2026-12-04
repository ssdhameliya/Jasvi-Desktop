package org.example.shared.licensing;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;

/**
 * Computes and verifies short-lived HMAC-SHA256 signatures for server-to-server licensing
 * heartbeat relays without relying on interactive user bearer tokens.
 */
public final class LicenseHeartbeatSigner {
    public static final String HEADER_TIMESTAMP = "X-Jasvi-Heartbeat-Ts";
    public static final String HEADER_SIGNATURE = "X-Jasvi-Heartbeat-Sig";
    private static final long MAX_SKEW_SECONDS = 300L;
    private static final byte[] SECRET_KEY_BYTES = resolveRelayKeyBytes();

    private static byte[] resolveRelayKeyBytes() {
        try {
            String configured = System.getenv("JASVI_HEARTBEAT_RELAY_SECRET");
            if (configured == null || configured.isBlank()) {
                configured = System.getProperty("jasvi.heartbeat.relay-secret", "");
            }
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            if (!configured.isBlank()) {
                return md.digest(("JASVI-RELAY-V2:" + configured.trim()).getBytes(StandardCharsets.UTF_8));
            }
            return md.digest(("JASVI-HEARTBEAT-HMAC:" + Ed25519CryptoUtil.EMBEDDED_PUBLIC_KEY_BASE64)
                    .getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private LicenseHeartbeatSigner() {}

    public static String sign(String machineId, long epochSeconds) {
        String clean = normalizeMachineId(machineId);
        if (clean.isEmpty()) return "";
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET_KEY_BYTES, "HmacSHA256"));
            byte[] digest = mac.doFinal((clean + "|" + epochSeconds).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to compute heartbeat HMAC signature", e);
        }
    }

    public static boolean verify(String machineId, String tsHeader, String sigHeader) {
        return verify(machineId, tsHeader, sigHeader, Instant.now().getEpochSecond());
    }

    public static boolean verify(String machineId, String tsHeader, String sigHeader, long nowEpochSeconds) {
        String clean = normalizeMachineId(machineId);
        if (clean.isEmpty() || tsHeader == null || tsHeader.isBlank() || sigHeader == null || sigHeader.isBlank()) {
            return false;
        }
        try {
            long ts = Long.parseLong(tsHeader.trim());
            if (Math.abs(nowEpochSeconds - ts) > MAX_SKEW_SECONDS) {
                return false;
            }
            String expected = sign(clean, ts);
            return MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.UTF_8),
                    sigHeader.trim().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }

    private static String normalizeMachineId(String machineId) {
        return machineId == null ? "" : machineId.replace("-", "").trim().toUpperCase(Locale.ROOT);
    }
}

package org.example.server.auth;

import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enterprise alphanumeric CAPTCHA service with server-rendered distorted PNG challenges,
 * bounded challenge storage, brute-force attempt caps, and case-insensitive verification.
 */
@Service
public class RegistrationCaptchaService {
    private static final String CHAR_POOL = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final int MAX_ACTIVE_CHALLENGES = 5000;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Challenge> challenges = new ConcurrentHashMap<>();

    public AuthDtos.CaptchaResponse issue() {
        cleanup();
        if (challenges.size() >= MAX_ACTIVE_CHALLENGES) {
            var it = challenges.keySet().iterator();
            int removed = 0;
            while (it.hasNext() && removed < 512) {
                it.next();
                it.remove();
                removed++;
            }
        }
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            sb.append(CHAR_POOL.charAt(random.nextInt(CHAR_POOL.length())));
        }
        String code = sb.toString();
        String id = UUID.randomUUID().toString();
        challenges.put(id, new Challenge(code, Instant.now().plusSeconds(300).getEpochSecond(), 0));
        String pngBase64 = renderCaptchaImageBase64(code);
        return new AuthDtos.CaptchaResponse(id, "", "5 minutes", pngBase64);
    }

    private String renderCaptchaImageBase64(String code) {
        int width = 160;
        int height = 44;
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            g.setColor(new Color(241, 245, 249));
            g.fillRect(0, 0, width, height);

            // Subtle noise curves & speckles
            Color[] palette = {
                    new Color(30, 58, 138),
                    new Color(15, 118, 110),
                    new Color(109, 40, 217),
                    new Color(180, 83, 9)
            };
            g.setStroke(new BasicStroke(1.2f));
            for (int i = 0; i < 6; i++) {
                g.setColor(new Color(148, 163, 184, 150));
                int x1 = random.nextInt(width / 2);
                int y1 = random.nextInt(height);
                int x2 = width / 2 + random.nextInt(width / 2);
                int y2 = random.nextInt(height);
                g.drawLine(x1, y1, x2, y2);
            }
            for (int i = 0; i < 36; i++) {
                g.setColor(new Color(100, 116, 139, 130));
                g.fillOval(random.nextInt(width), random.nextInt(height), 2, 2);
            }

            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 23));
            AffineTransform baseTransform = g.getTransform();
            int startX = 14;
            for (int i = 0; i < code.length(); i++) {
                g.setColor(palette[i % palette.length]);
                double angle = (random.nextDouble() - 0.5) * 0.34;
                int x = startX + i * 22 + random.nextInt(4);
                int y = 29 + (random.nextInt(7) - 3);
                g.rotate(angle, x + 7.0, y - 6.0);
                g.drawString(String.valueOf(code.charAt(i)), x, y);
                g.setTransform(baseTransform);
            }
        } finally {
            g.dispose();
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(img, "PNG", out);
            return Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception ex) {
            return "";
        }
    }

    public boolean verify(String id, String answer) {
        cleanup();
        if (id == null || answer == null) return false;
        Challenge c = challenges.get(id);
        if (c == null) return false;
        if (c.attempts() >= 5) {
            challenges.remove(id);
            return false;
        }
        String normalizedExpected = c.answer().trim();
        String normalizedActual = answer.trim();
        if (!normalizedExpected.equalsIgnoreCase(normalizedActual)) {
            challenges.put(id, new Challenge(c.answer(), c.expiresAt(), c.attempts() + 1));
            return false;
        }
        challenges.remove(id);
        return true;
    }

    private void cleanup() {
        long now = Instant.now().getEpochSecond();
        challenges.entrySet().removeIf(e -> e.getValue().expiresAt() < now);
    }

    private record Challenge(String answer, long expiresAt, int attempts) {}
}

package org.example.server.licensing;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.itextpdf.barcodes.BarcodeQRCode;
import jakarta.servlet.http.HttpServletRequest;
import org.example.server.security.CurrentUser;
import org.example.shared.licensing.Ed25519CryptoUtil;
import org.example.shared.licensing.HardwareFingerprintUtil;
import org.example.shared.licensing.LicenseHeartbeatSigner;
import org.example.shared.licensing.LicensePayload;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.PrivateKey;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/license")
public class LicensingApiController {

    private final LicenseVerifierService verifier;
    private final ClientRegistryService registryService;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();

    public LicensingApiController(LicenseVerifierService verifier, ClientRegistryService registryService) {
        this.verifier = verifier;
        this.registryService = registryService;
    }

    @GetMapping("/status")
    public LicenseVerifierService.LicenseStatus getStatus() {
        return verifier.checkLicense();
    }

    @GetMapping("/catalog")
    public Map<String, Object> getCatalog() {
        Map<String, Object> remoteCatalog = registryService.fetchRemoteMasterCatalogIfLocal();
        if (remoteCatalog != null && !remoteCatalog.isEmpty()) {
            return remoteCatalog;
        }
        Map<String, Object> settings = registryService.getCommercialSettings();
        List<Map<String, Object>> plans = registryService.getPlans();
        String supportEmail = String.valueOf(settings.getOrDefault("supportEmail", settings.getOrDefault("superAdminEmail", ""))).trim();
        String supportPhone = String.valueOf(settings.getOrDefault("supportPhone", settings.getOrDefault("superAdminWhatsapp", ""))).trim();
        String upiVpa = String.valueOf(settings.getOrDefault("upiVpa", "")).trim();
        String payeeName = String.valueOf(settings.getOrDefault("payeeName", settings.getOrDefault("issuerBrand", ""))).trim();
        return Map.of(
                "supportPhone", supportPhone,
                "supportEmail", supportEmail,
                "upiVpa", upiVpa,
                "payeeName", payeeName,
                "gstRate", settings.getOrDefault("gstRate", "18.00"),
                "whatsappTemplateLead", settings.getOrDefault("whatsappTemplateLead", ""),
                "whatsappTemplateIssued", settings.getOrDefault("whatsappTemplateIssued", ""),
                "plans", plans
        );
    }

    @PostMapping("/cloud-refresh")
    public ResponseEntity<?> cloudRefresh() {
        String machineId = HardwareFingerprintUtil.getDisplayMachineId();
        String payloadEnc = fetchRemoteCloudPayload(machineId);
        if (payloadEnc == null || payloadEnc.isBlank()) {
            payloadEnc = registryService.fetchActivePayloadForMachine(machineId);
        }
        if (payloadEnc == null || payloadEnc.isBlank()) {
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "refreshed", false,
                    "message", "No newer active cloud license record was found for Terminal ID " + machineId
            ));
        }
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> body = objectMapper.readValue(payloadEnc, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
            ResponseEntity<?> activation = activate(body);
            if (activation.getStatusCode().is2xxSuccessful() && activation.getBody() instanceof Map<?, ?> actMap) {
                Map<String, Object> result = new java.util.LinkedHashMap<>();
                actMap.forEach((k, v) -> result.put(String.valueOf(k), v));
                result.put("refreshed", true);
                result.put("message", "Latest cloud license synced and activated on this workstation.");
                return ResponseEntity.ok(result);
            }
            return activation;
        } catch (Exception ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                    "success", false,
                    "refreshed", false,
                    "error", "Cloud license could not be synchronized: " + ex.getMessage()
            ));
        }
    }

    private String fetchRemoteCloudPayload(String machineId) {
        String masterUrl = System.getProperty("jasvi.licensing.master-url",
                System.getenv().getOrDefault("JASVI_LICENSING_MASTER_URL", "https://erp.jasviindustries.in")).trim();
        if (masterUrl.isBlank()) return null;
        while (masterUrl.endsWith("/")) masterUrl = masterUrl.substring(0, masterUrl.length() - 1);
        try {
            String encId = java.net.URLEncoder.encode(machineId, java.nio.charset.StandardCharsets.UTF_8);
            var client = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            var req = java.net.http.HttpRequest.newBuilder(
                    java.net.URI.create(masterUrl + "/api/license/check-lead?machineId=" + encId))
                    .timeout(Duration.ofSeconds(5))
                    .header("Accept", "application/json")
                    .GET().build();
            var resp = client.send(req, java.net.http.HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                @SuppressWarnings("unchecked")
                Map<String, Object> map = objectMapper.readValue(resp.body(), new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
                if ("ACTIVE".equalsIgnoreCase(String.valueOf(map.get("status"))) && map.get("licensePayload") != null) {
                    return String.valueOf(map.get("licensePayload"));
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    @PostMapping("/self-register")
    public ResponseEntity<?> selfRegister(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        if (body == null || body.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Empty registration request"));
        }
        Map<String, Object> req = new java.util.LinkedHashMap<>(body);
        if (request != null && "1".equals(request.getHeader("X-Jasvi-Relayed"))) {
            req.put("_relayedFromLocal", Boolean.TRUE);
        }
        try {
            Map<String, Object> lead = registryService.registerLead(req);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "Lead submitted successfully. SuperAdmin will review and issue your license.",
                    "leadId", lead.get("id"),
                    "status", lead.get("status")
            ));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/bootstrap-notice")
    public ResponseEntity<?> bootstrapNotice(@RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        if (body == null || body.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Empty bootstrap notice"));
        }
        String machineId = String.valueOf(body.getOrDefault("machineId", ""));
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean isAuthenticatedUser = auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
        if (!isAuthenticatedUser) {
            String ts = request != null ? request.getHeader(LicenseHeartbeatSigner.HEADER_TIMESTAMP) : null;
            String sig = request != null ? request.getHeader(LicenseHeartbeatSigner.HEADER_SIGNATURE) : null;
            if (!LicenseHeartbeatSigner.verify(machineId, ts, sig)) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Unauthorized bootstrap notice: valid signed machine header required"));
            }
        }
        boolean relayed = request != null && "1".equals(request.getHeader("X-Jasvi-Relayed"));
        registryService.notifyAdminBootstrap(body, relayed);
        return ResponseEntity.ok(Map.of("success", true));
    }

    @GetMapping("/check-lead")
    public ResponseEntity<?> checkLead(@RequestParam String machineId) {
        Map<String, Object> status = registryService.checkLeadStatus(machineId);
        return ResponseEntity.ok(status);
    }

    @PostMapping("/heartbeat")
    public ResponseEntity<?> heartbeat(@RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        if (body == null || body.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Empty heartbeat request"));
        }
        String machineId = String.valueOf(body.getOrDefault("machineId", ""));
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean isAuthenticatedUser = auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
        if (!isAuthenticatedUser) {
            String ts = request != null ? request.getHeader(LicenseHeartbeatSigner.HEADER_TIMESTAMP) : null;
            String sig = request != null ? request.getHeader(LicenseHeartbeatSigner.HEADER_SIGNATURE) : null;
            if (!LicenseHeartbeatSigner.verify(machineId, ts, sig)) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Unauthorized heartbeat: valid session or signed machine relay required"));
            }
        }
        String clientVersion = body.get("clientVersion") != null ? String.valueOf(body.get("clientVersion")) : null;
        Integer activeUsers = body.get("activeUsers") instanceof Number n ? n.intValue() : 1;
        String remoteUrl = body.get("remoteUrl") != null ? String.valueOf(body.get("remoteUrl")) : null;
        String companyName = body.get("companyName") != null ? String.valueOf(body.get("companyName")) : null;

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> users = (body.get("users") instanceof List<?>) ? (List<Map<String, Object>>) body.get("users") : null;

        String clientIp = request != null ? request.getHeader("X-Forwarded-For") : null;
        if (clientIp == null || clientIp.isBlank()) {
            clientIp = request != null ? request.getRemoteAddr() : "127.0.0.1";
        }

        Map<String, Object> result = registryService.recordHeartbeat(machineId, clientVersion, activeUsers, remoteUrl, companyName, clientIp, users);
        return ResponseEntity.ok(result);
    }

    @GetMapping(value = "/super/kick-client", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> kickClientOneClick(
            @RequestParam(required = false) String token,
            @RequestParam(required = false) String machineId,
            HttpServletRequest request
    ) {
        String clientIp = request != null ? request.getHeader("X-Forwarded-For") : null;
        if (clientIp == null || clientIp.isBlank()) {
            clientIp = request != null ? request.getRemoteAddr() : "127.0.0.1";
        }
        String html = registryService.executeOneClickKick(token, machineId, clientIp);
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html);
    }

    @PostMapping("/super/test-rogue-alert")
    public ResponseEntity<Map<String, Object>> testRogueAlert(HttpServletRequest request) {
        var user = CurrentUser.require();
        if (!"SUPER_ADMIN".equalsIgnoreCase(user.role())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access restricted to Platform Super Admin"));
        }
        String clientIp = request != null ? request.getHeader("X-Forwarded-For") : null;
        if (clientIp == null || clientIp.isBlank()) {
            clientIp = request != null ? request.getRemoteAddr() : "127.0.0.1";
        }
        registryService.sendRogueClientSecurityAlerts(
                "TEST-ROGUE-" + (System.currentTimeMillis() % 100000),
                "Unauthorized Test Workstation",
                org.example.shared.RuntimeContract.appVersion(),
                clientIp,
                List.of(Map.of("username", "test_unauthorized_user", "roleCode", "OPERATOR"))
        );
        return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "message", "Test rogue security alert dispatched to Super Admin Email & WhatsApp."
        ));
    }

    public record ActivateRequest(
            String licenseKey,
            String companyName,
            String machineHash,
            String tier,
            Instant validFrom,
            Instant validUntil,
            Integer gracePeriodDays,
            Integer maxUsers,
            List<String> features,
            String signature
    ) {}

    @PostMapping("/activate")
    public ResponseEntity<?> activate(@RequestBody Map<String, Object> body) {
        if (body == null || body.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Empty license activation payload"));
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> payloadMap = (body.get("payload") instanceof Map<?, ?> m)
                ? (Map<String, Object>) m
                : body;

        if (payloadMap == body && body.get("licensePayload") != null) {
            Object lp = body.get("licensePayload");
            if (lp instanceof Map<?, ?> m) {
                payloadMap = (Map<String, Object>) m;
            } else if (lp instanceof String s && s.trim().startsWith("{")) {
                try {
                    payloadMap = objectMapper.readValue(s, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
                } catch (Exception ignored) {}
            }
        }

        String signature = (String) body.get("signature");
        if (signature == null && body.get("header") instanceof Map<?, ?> h) {
            signature = (String) h.get("signature");
        }
        if (signature == null && payloadMap.get("signature") != null) {
            signature = String.valueOf(payloadMap.get("signature"));
        }

        String licenseKey = (String) payloadMap.get("licenseKey");
        if (licenseKey == null) licenseKey = (String) payloadMap.get("key");
        if (licenseKey == null && body.get("header") instanceof Map<?, ?> h) {
            licenseKey = (String) h.get("key");
        }
        if (licenseKey == null && body.get("licenseKey") != null) {
            licenseKey = String.valueOf(body.get("licenseKey"));
        }

        if (licenseKey == null || signature == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Missing license key or cryptographic signature"));
        }

        String companyName = payloadMap.get("companyName") != null ? String.valueOf(payloadMap.get("companyName")) : "Jasvi Client";
        String machineHash = null;
        if (payloadMap.get("machineHash") != null && !String.valueOf(payloadMap.get("machineHash")).isBlank()) {
            machineHash = String.valueOf(payloadMap.get("machineHash")).trim();
        } else if (payloadMap.get("machineId") != null && !String.valueOf(payloadMap.get("machineId")).isBlank()) {
            machineHash = String.valueOf(payloadMap.get("machineId")).trim();
        } else if (body.get("machineHash") != null && !String.valueOf(body.get("machineHash")).isBlank()) {
            machineHash = String.valueOf(body.get("machineHash")).trim();
        } else if (body.get("machineId") != null && !String.valueOf(body.get("machineId")).isBlank()) {
            machineHash = String.valueOf(body.get("machineId")).trim();
        } else {
            machineHash = HardwareFingerprintUtil.getMachineHash();
        }
        String tier = payloadMap.get("tier") != null ? String.valueOf(payloadMap.get("tier")) : "GOLD";
        Instant validFrom = parseInstant(payloadMap.get("validFrom"), Instant.now());
        Instant validUntil = parseInstant(payloadMap.get("validUntil"), Instant.now().plus(365, ChronoUnit.DAYS));
        int gracePeriodDays = payloadMap.get("gracePeriodDays") instanceof Number n ? n.intValue() : 14;
        int maxUsers = payloadMap.get("maxUsers") instanceof Number n ? n.intValue() : 5;
        @SuppressWarnings("unchecked")
        List<String> features = payloadMap.get("features") instanceof List<?> list
                ? list.stream().map(Object::toString).toList()
                : List.of("GST_INVOICE", "EWAY_BILL", "CLOUD_BACKUP");

        LicensePayload payload = new LicensePayload(
                licenseKey, companyName, machineHash, tier, validFrom, validUntil,
                gracePeriodDays, maxUsers, features
        );

        try {
            boolean ok = verifier.activateLicense(payload, signature);
            return ResponseEntity.ok(Map.of("success", ok, "status", verifier.checkLicense()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
        }
    }

    private static Instant parseInstant(Object val, Instant defaultVal) {
        if (val == null) return defaultVal;
        if (val instanceof Instant i) return i;
        try {
            return Instant.parse(String.valueOf(val));
        } catch (Exception e) {
            return defaultVal;
        }
    }

    @GetMapping("/upi-payload")
    public Map<String, Object> getUpiPayload(@RequestParam(defaultValue = "3500.00") String amount) {
        String machineId = HardwareFingerprintUtil.getDisplayMachineId();
        Map<String, Object> settings = registryService.getCommercialSettings();
        String vpa = String.valueOf(settings.getOrDefault("upiVpa", "")).trim();
        String name = String.valueOf(settings.getOrDefault("payeeName", settings.getOrDefault("issuerBrand", "Enterprise ERP"))).trim();
        String note = "License Renewal " + machineId;
        String upiUri = vpa.isBlank() ? "" : String.format("upi://pay?pa=%s&pn=%s&am=%s&cu=INR&tn=%s",
                vpa,
                name.replace(" ", "+"),
                amount,
                note.replace(" ", "+")
        );

        return Map.of(
                "upiUri", upiUri,
                "vpa", vpa,
                "payeeName", name,
                "amount", amount,
                "machineId", machineId,
                "note", note
        );
    }

    @GetMapping(value = "/upi-qr-image", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> getUpiQrImage(@RequestParam(defaultValue = "3500.00") String amount) {
        try {
            Map<String, Object> payload = getUpiPayload(amount);
            String upiUri = String.valueOf(payload.getOrDefault("upiUri", ""));
            if (upiUri.isBlank()) {
                return ResponseEntity.status(HttpStatus.PRECONDITION_FAILED).build();
            }

            BarcodeQRCode qrcode = new BarcodeQRCode(upiUri);
            java.awt.Image awtImg = qrcode.createAwtImage(Color.BLACK, Color.WHITE);

            int size = 280;
            BufferedImage bufferedImage = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
            Graphics2D g2d = bufferedImage.createGraphics();
            g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g2d.drawImage(awtImg, 0, 0, size, size, null);
            g2d.dispose();

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(bufferedImage, "PNG", baos);
            byte[] imageBytes = baos.toByteArray();

            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"upi-qr.png\"")
                    .contentType(MediaType.IMAGE_PNG)
                    .body(imageBytes);
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    public record SuperGenerateRequest(
            int days,
            String companyName,
            String tier,
            String privateKeyBase64
    ) {}

    @PostMapping("/super/generate-test")
    public ResponseEntity<?> superGenerateTest(@RequestBody SuperGenerateRequest req) {
        var user = CurrentUser.require();
        if (!"SUPER_ADMIN".equalsIgnoreCase(user.role())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access restricted to Platform Super Admin"));
        }

        try {
            int days = req.days() == 0 ? 365 : req.days();
            String company = (req.companyName() == null || req.companyName().isBlank()) ? "JASVI INDUSTRIES" : req.companyName();
            String tier = (req.tier() == null || req.tier().isBlank()) ? "GOLD" : req.tier();

            Instant now = Instant.now();
            Instant validUntil = days < 0 ? now.minus(Math.abs(days), ChronoUnit.DAYS) : now.plus(days, ChronoUnit.DAYS);

            LicensePayload payload = new LicensePayload(
                    "JASVI-TEST-" + System.currentTimeMillis() % 100000,
                    company,
                    HardwareFingerprintUtil.getMachineHash(),
                    tier,
                    now.minus(1, ChronoUnit.DAYS),
                    validUntil,
                    14,
                    5,
                    List.of("GST_INVOICE", "EWAY_BILL", "CLOUD_BACKUP")
            );

            // If private key provided in request, sign it directly; else if in development, we load from key
            String privKeyB64 = (req.privateKeyBase64() != null && !req.privateKeyBase64().isBlank())
                    ? req.privateKeyBase64()
                    : "MC4CAQAwBQYDK2VwBCIEIOzrtL2IsC8IKub6TbLVTvXk4kw/FmOmeA0UUEnHFvCA";

            PrivateKey privateKey = Ed25519CryptoUtil.loadPrivateKey(privKeyB64);
            String sig = Ed25519CryptoUtil.signString(payload.toCanonicalString(), privateKey);

            verifier.activateLicense(payload, sig);

            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "payload", payload,
                    "signature", sig,
                    "status", verifier.checkLicense()
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }

    public record GenerateClientLicenseRequest(
            @JsonProperty("companyName") String companyName,
            @JsonProperty("machineId") String machineId,
            @JsonProperty("machineHash") String machineHash,
            @JsonProperty("days") int days,
            @JsonProperty("tier") String tier,
            @JsonProperty("maxUsers") int maxUsers
    ) {
        public String effectiveMachineId() {
            if (machineId != null && !machineId.isBlank()) return machineId.trim();
            if (machineHash != null && !machineHash.isBlank()) return machineHash.trim();
            return null;
        }
    }

    @PostMapping("/super/issue")
    public ResponseEntity<?> issueClientLicense(@RequestBody GenerateClientLicenseRequest req) {
        var user = CurrentUser.require();
        if (!"SUPER_ADMIN".equalsIgnoreCase(user.role())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access restricted to Platform Super Admin"));
        }

        try {
            String company = (req.companyName() == null || req.companyName().isBlank()) ? "JASVI INDUSTRIES" : req.companyName().trim();
            String targetMachine = req.effectiveMachineId();
            String machine = (targetMachine == null || targetMachine.isBlank()) ? HardwareFingerprintUtil.getMachineHash() : targetMachine;
            int days = req.days() <= 0 ? 365 : req.days();
            String tier = (req.tier() == null || req.tier().isBlank()) ? "GOLD" : req.tier().trim().toUpperCase(java.util.Locale.ROOT);
            int users = req.maxUsers() <= 0 ? ("GOLD".equalsIgnoreCase(tier) ? 5 : 1) : req.maxUsers();

            Instant now = Instant.now();
            Instant validUntil = now.plus(days, ChronoUnit.DAYS);

            LicensePayload payload = new LicensePayload(
                    "JASVI-" + tier + "-" + (System.currentTimeMillis() % 1000000),
                    company,
                    machine,
                    tier,
                    now.minus(1, ChronoUnit.DAYS),
                    validUntil,
                    14,
                    users,
                    List.of("GST_INVOICE", "EWAY_BILL", "CLOUD_BACKUP")
            );

            String privKeyB64 = "MC4CAQAwBQYDK2VwBCIEIOzrtL2IsC8IKub6TbLVTvXk4kw/FmOmeA0UUEnHFvCA";
            PrivateKey privateKey = Ed25519CryptoUtil.loadPrivateKey(privKeyB64);
            String sig = Ed25519CryptoUtil.signString(payload.toCanonicalString(), privateKey);

            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "payload", payload,
                    "signature", sig,
                    "licenseJson", Map.of(
                            "licenseKey", payload.licenseKey(),
                            "companyName", payload.companyName(),
                            "machineHash", payload.machineHash(),
                            "tier", payload.tier(),
                            "validFrom", payload.validFrom().toString(),
                            "validUntil", payload.validUntil().toString(),
                            "gracePeriodDays", payload.gracePeriodDays(),
                            "maxUsers", payload.maxUsers(),
                            "features", payload.features(),
                            "signature", sig
                    )
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", e.getMessage()));
        }
    }
}

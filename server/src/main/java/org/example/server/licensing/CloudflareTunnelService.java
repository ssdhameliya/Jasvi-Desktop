package org.example.server.licensing;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class CloudflareTunnelService {

    private static final Logger log = LoggerFactory.getLogger(CloudflareTunnelService.class);
    private static final Pattern TUNNEL_URL_PATTERN = Pattern.compile("https://[a-zA-Z0-9-]+\\.trycloudflare\\.com");
    private static final String DOWNLOAD_URL_WINDOWS = "https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-windows-amd64.exe";

    private final AtomicReference<Process> currentProcess = new AtomicReference<>(null);
    private final AtomicReference<String> status = new AtomicReference<>("OFFLINE");
    private final AtomicReference<String> liveUrl = new AtomicReference<>(null);
    private final AtomicReference<Instant> startedAt = new AtomicReference<>(null);
    private final AtomicReference<String> lastError = new AtomicReference<>(null);
    private int currentPort = 58080;

    @org.springframework.beans.factory.annotation.Value("${dse.deployment.environment:LOCAL}")
    private String deploymentEnvironment = "LOCAL";

    public synchronized Map<String, Object> startTunnel(int port) {
        String env = deploymentEnvironment == null ? "LOCAL" : deploymentEnvironment.trim().toUpperCase(java.util.Locale.ROOT);
        if ("PROD".equals(env) || "PRODUCTION".equals(env) || "UAT".equals(env) || "STAGING".equals(env)) {
            throw new IllegalStateException("Ad-hoc remote tunnels are disabled on cloud deployments (" + env + ").");
        }
        if ("ONLINE".equals(status.get()) && currentProcess.get() != null && currentProcess.get().isAlive()) {
            return getStatus();
        }

        stopTunnel();
        this.currentPort = port > 0 ? port : 58080;
        status.set("STARTING");
        lastError.set(null);
        liveUrl.set(null);

        Thread.ofVirtual().name("cloudflare-tunnel-worker").start(() -> {
            try {
                Path binaryPath = resolveOrDownloadBinary();
                if (binaryPath == null || !Files.exists(binaryPath)) {
                    status.set("OFFLINE");
                    lastError.set("Cloudflared binary not available and auto-download failed.");
                    log.error("[CloudflareTunnel] {}", lastError.get());
                    return;
                }

                ProcessBuilder pb = new ProcessBuilder(
                        binaryPath.toAbsolutePath().toString(),
                        "tunnel",
                        "--url", "http://127.0.0.1:" + currentPort,
                        "--no-autoupdate"
                );
                pb.redirectErrorStream(true);

                Process proc = pb.start();
                currentProcess.set(proc);

                try (BufferedReader reader = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        log.info("[cloudflared] {}", line);
                        Matcher m = TUNNEL_URL_PATTERN.matcher(line);
                        if (m.find()) {
                            String url = m.group();
                            liveUrl.set(url);
                            startedAt.set(Instant.now());
                            status.set("ONLINE");
                            log.info("[CloudflareTunnel] Live HTTPS endpoint established: {}", url);
                        }
                    }
                }

                int exitCode = proc.waitFor();
                log.info("[CloudflareTunnel] Process exited with code {}", exitCode);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                lastError.set("Tunnel error: " + e.getMessage());
                log.error("[CloudflareTunnel] Execution error", e);
            } finally {
                status.set("OFFLINE");
                liveUrl.set(null);
                startedAt.set(null);
                currentProcess.set(null);
            }
        });

        // Wait up to 8 seconds for initial detection
        long startWait = System.currentTimeMillis();
        while (System.currentTimeMillis() - startWait < 8000) {
            if ("ONLINE".equals(status.get())) break;
            try {
                Thread.sleep(250);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        return getStatus();
    }

    public synchronized Map<String, Object> stopTunnel() {
        Process proc = currentProcess.getAndSet(null);
        if (proc != null && proc.isAlive()) {
            try {
                proc.destroy();
                if (!proc.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
                    proc.destroyForcibly();
                }
            } catch (Exception ignored) {}
        }
        status.set("OFFLINE");
        liveUrl.set(null);
        startedAt.set(null);
        return getStatus();
    }

    public Map<String, Object> getStatus() {
        String currentStatus = status.get();
        String url = liveUrl.get();
        Instant start = startedAt.get();
        long uptime = (start != null && "ONLINE".equals(currentStatus))
                ? Duration.between(start, Instant.now()).getSeconds()
                : 0L;

        boolean isActive = "ONLINE".equals(currentStatus);
        String resolvedUrl = url != null ? url : "";
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        map.put("status", currentStatus);
        map.put("active", isActive);
        map.put("url", resolvedUrl);
        map.put("liveUrl", resolvedUrl);
        map.put("uptimeSeconds", uptime);
        map.put("port", currentPort);
        map.put("startedAt", start != null ? start.toString() : "");
        map.put("error", lastError.get() != null ? lastError.get() : "");
        return map;
    }

    private Path resolveOrDownloadBinary() {
        // 1. Check local runtime/bin/cloudflared.exe
        Path p1 = Path.of("runtime", "bin", "cloudflared.exe");
        if (Files.isExecutable(p1)) return p1;

        // 2. Check user home .jasvi/bin
        String userHome = System.getProperty("user.home", ".");
        Path jasviBin = Path.of(userHome, ".jasvi", "bin", "cloudflared.exe");
        if (Files.isExecutable(jasviBin)) return jasviBin;

        // 3. Download official HTTPS binary to private .jasvi/bin (never execute arbitrary PATH binaries)
        try {
            log.info("[CloudflareTunnel] Downloading official portable cloudflared binary to: {}", jasviBin);
            Files.createDirectories(jasviBin.getParent());
            HttpClient client = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(15))
                    .build();

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(DOWNLOAD_URL_WINDOWS))
                    .timeout(Duration.ofSeconds(60))
                    .build();

            HttpResponse<byte[]> resp = client.send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (resp.statusCode() == 200 && resp.body() != null && resp.body().length > 1024 * 1024
                    && resp.body()[0] == 'M' && resp.body()[1] == 'Z') {
                String expectedSha = System.getenv("JASVI_CLOUDFLARED_SHA256");
                if (expectedSha == null || expectedSha.isBlank()) {
                    expectedSha = System.getProperty("jasvi.cloudflared.sha256", "");
                }
                if (!expectedSha.isBlank()) {
                    byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(resp.body());
                    String actualSha = java.util.HexFormat.of().formatHex(digest);
                    if (!actualSha.equalsIgnoreCase(expectedSha.trim())) {
                        log.error("[CloudflareTunnel] Checksum mismatch for downloaded cloudflared binary.");
                        return null;
                    }
                }
                Files.write(jasviBin, resp.body());
                jasviBin.toFile().setExecutable(true);
                log.info("[CloudflareTunnel] Download complete ({} bytes)", Files.size(jasviBin));
                return jasviBin;
            } else {
                log.error("[CloudflareTunnel] Download failed or invalid executable payload (HTTP {})", resp.statusCode());
            }
        } catch (Exception e) {
            log.error("[CloudflareTunnel] Failed downloading cloudflared", e);
        }

        return null;
    }

    @PreDestroy
    public void cleanup() {
        stopTunnel();
    }
}

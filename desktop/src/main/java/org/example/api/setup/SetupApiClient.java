package org.example.api.setup;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.example.api.ApiRuntime;
import org.example.config.ConfigManager;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/** First-run setup is persisted by Spring; JavaFX never writes setup data directly to PostgreSQL. */
public final class SetupApiClient {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SetupStatusDto(
            boolean required,
            long userCount,
            long adminCount,
            boolean workspaceInitialized,
            boolean requiresWorkspaceSetup,
            boolean requiresAdminSetup
    ) {}

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();

    public void initializeWorkspace(String companyName, String phone, String companyEmail, String gstin, String address) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("companyName", nz(companyName));
        body.put("phone", nz(phone));
        body.put("companyEmail", nz(companyEmail));
        body.put("gstin", nz(gstin));
        body.put("address", nz(address));
        postJson("/api/setup/workspace", body, "Workspace setup API");
    }

    public void bootstrap(String companyName, String phone, String companyEmail, String gstin, String address,
                          String adminName, String adminUsername, String adminEmail, String adminPassword) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("companyName", nz(companyName));
        body.put("phone", nz(phone));
        body.put("companyEmail", nz(companyEmail));
        body.put("gstin", nz(gstin));
        body.put("address", nz(address));
        body.put("adminName", nz(adminName));
        body.put("adminUsername", nz(adminUsername));
        body.put("adminEmail", nz(adminEmail));
        body.put("adminPassword", adminPassword == null ? "" : adminPassword);
        postJson("/api/setup/bootstrap", body, "Setup API");
    }

    public SetupStatusDto fetchStatus() {
        HttpRequest request = HttpRequest.newBuilder(URI.create(ConfigManager.getDataApiBaseUrl() + "/api/setup/status"))
                .timeout(Duration.ofSeconds(15)).GET().build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException(ApiRuntime.errorMessage("Setup status API", response.statusCode(), response.body()));
            }
            return ApiRuntime.JSON.readValue(response.body(), SetupStatusDto.class);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Setup status check interrupted", e);
        } catch (Exception e) {
            if (e instanceof IllegalStateException ise) throw ise;
            throw new IllegalStateException("Unable to verify workspace setup", e);
        }
    }

    public boolean requiresSetup() {
        return fetchStatus().requiresWorkspaceSetup();
    }

    private void postJson(String path, Map<String, Object> body, String label) {
        try {
            String json = ApiRuntime.JSON.writeValueAsString(body);
            HttpRequest request = HttpRequest.newBuilder(URI.create(ConfigManager.getDataApiBaseUrl() + path))
                    .timeout(Duration.ofSeconds(15)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8)).build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException(ApiRuntime.errorMessage(label, response.statusCode(), response.body()));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Setup interrupted", e);
        } catch (Exception e) {
            if (e instanceof IllegalStateException ise) throw ise;
            throw new IllegalStateException("Unable to complete setup through Spring API: " + e.getMessage(), e);
        }
    }

    private static String nz(String value) {
        return value == null ? "" : value.trim();
    }
}

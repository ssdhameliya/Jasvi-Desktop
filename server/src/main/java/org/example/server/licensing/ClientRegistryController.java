package org.example.server.licensing;

import org.example.server.security.CurrentUser;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/license/registry")
public class ClientRegistryController {

    private final ClientRegistryService registryService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SubscriptionLifecycleScheduler watchdogScheduler;

    public ClientRegistryController(ClientRegistryService registryService) {
        this.registryService = registryService;
    }

    private void requireSuperAdmin() {
        var user = CurrentUser.require();
        if (!"SUPER_ADMIN".equalsIgnoreCase(user.role())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Access restricted strictly to Platform Super Admin"
            );
        }
    }

    @GetMapping("/clients")
    public List<Map<String, Object>> getClients(
            @RequestParam(required = false) String query,
            @RequestParam(required = false, defaultValue = "ALL") String status
    ) {
        requireSuperAdmin();
        return registryService.getClients(query, status);
    }

    @GetMapping("/clients/{id}")
    public Map<String, Object> getClientById(@PathVariable Long id) {
        requireSuperAdmin();
        return registryService.getClientById(id);
    }

    @PostMapping("/clients")
    public Map<String, Object> registerClient(@RequestBody Map<String, Object> clientReq) {
        requireSuperAdmin();
        return registryService.registerClient(clientReq);
    }

    @PostMapping("/renew/{id}")
    public Map<String, Object> renewClient(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body
    ) {
        requireSuperAdmin();
        int days = 365;
        if (body != null && body.get("days") instanceof Number n) {
            days = n.intValue();
        }
        String utr = body != null && body.get("utrReference") != null ? String.valueOf(body.get("utrReference")) : null;
        Double amountPaid = body != null && body.get("amountPaid") instanceof Number n ? n.doubleValue() : null;
        return registryService.renewClient(id, days, utr, amountPaid);
    }

    @PostMapping("/revoke/{id}")
    public ResponseEntity<?> revokeClient(@PathVariable Long id) {
        requireSuperAdmin();
        boolean ok = registryService.revokeClient(id);
        return ResponseEntity.ok(Map.of("success", ok, "id", id, "status", "REVOKED"));
    }

    @GetMapping("/stats")
    public Map<String, Object> getStats() {
        requireSuperAdmin();
        return registryService.getStats();
    }

    @GetMapping("/download/{id}")
    public ResponseEntity<byte[]> downloadLicenseFile(@PathVariable Long id) {
        requireSuperAdmin();
        Map<String, Object> client = registryService.getClientById(id);
        String licenseJson = String.valueOf(client.get("license_payload_enc"));
        String company = String.valueOf(client.getOrDefault("company_name", "client"))
                .replaceAll("[^a-zA-Z0-9_-]", "_");

        byte[] bytes = licenseJson.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + company + "-license.jlic\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(bytes);
    }

    @GetMapping("/commercial-settings")
    public Map<String, Object> getCommercialSettings() {
        requireSuperAdmin();
        return registryService.getCommercialSettings();
    }

    @PostMapping("/commercial-settings")
    public ResponseEntity<?> saveCommercialSettings(@RequestBody Map<String, Object> settings) {
        requireSuperAdmin();
        registryService.saveCommercialSettings(settings);
        var keyStatus = registryService.getSigningKeyStatus();
        return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Commercial settings saved successfully",
                "signingKeyConfigured", keyStatus.configured(),
                "signingKeySource", keyStatus.source(),
                "signingKeyEditable", keyStatus.editable(),
                "signingKeyStorageHint", keyStatus.storageHint()
        ));
    }

    @GetMapping("/plans")
    public List<Map<String, Object>> getPlans() {
        requireSuperAdmin();
        return registryService.getPlans();
    }

    @PostMapping("/plans")
    public Map<String, Object> savePlan(@RequestBody Map<String, Object> plan) {
        requireSuperAdmin();
        return registryService.savePlan(plan);
    }

    @DeleteMapping("/plans/{id}")
    public Map<String, Object> deletePlan(@PathVariable Long id) {
        requireSuperAdmin();
        return registryService.deletePlan(id);
    }

    @GetMapping("/leads")
    public List<Map<String, Object>> getLeads() {
        requireSuperAdmin();
        return registryService.getLeads();
    }

    @PostMapping("/leads/{id}/approve")
    public Map<String, Object> approveLead(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body
    ) {
        requireSuperAdmin();
        String actor = CurrentUser.require().username();
        String tier = body != null && body.get("tier") != null ? String.valueOf(body.get("tier")) : null;
        Integer days = body != null && body.get("days") instanceof Number n ? n.intValue() : null;
        Map<String, Object> client = registryService.approveLead(id, tier, days);
        Map<String, Object> dispatch = registryService.dispatchLicenseChannels(client);
        Thread.ofVirtual().name("superadmin-lead-approve-confirm").start(() ->
                registryService.dispatchSuperAdminLeadActionConfirmation(id, true, client, dispatch, null, actor));
        Map<String, Object> result = new java.util.LinkedHashMap<>(client);
        result.put("dispatch", dispatch);
        return result;
    }

    @PostMapping("/clients/{id}/dispatch")
    public Map<String, Object> dispatchChannels(@PathVariable Long id) {
        requireSuperAdmin();
        Map<String, Object> client = registryService.getClientById(id);
        return registryService.dispatchLicenseChannels(client);
    }

    @PostMapping("/clients/{id}/dispatch-email")
    public Map<String, Object> dispatchEmail(@PathVariable Long id) {
        requireSuperAdmin();
        Map<String, Object> client = registryService.getClientById(id);
        return registryService.dispatchEmailChannel(client);
    }

    @PostMapping("/clients/{id}/dispatch-whatsapp")
    public Map<String, Object> dispatchWhatsApp(@PathVariable Long id) {
        requireSuperAdmin();
        Map<String, Object> client = registryService.getClientById(id);
        return registryService.dispatchWhatsAppChannel(client);
    }

    @PostMapping("/leads/{id}/reject")
    public Map<String, Object> rejectLead(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body
    ) {
        requireSuperAdmin();
        String reason = body != null && body.get("reason") != null ? String.valueOf(body.get("reason")) : null;
        return registryService.rejectLead(id, reason, CurrentUser.require().username());
    }

    @DeleteMapping("/leads/{id}")
    public Map<String, Object> deleteLead(@PathVariable Long id) {
        requireSuperAdmin();
        return registryService.deleteLead(id);
    }

    @GetMapping("/clients/{machineId}/users")
    public List<Map<String, Object>> getClientUsers(
            @PathVariable String machineId,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false, defaultValue = "DAILY") String viewMode
    ) {
        requireSuperAdmin();
        return registryService.getClientUserTelemetry(machineId, date, from, to, viewMode);
    }

    @GetMapping("/clients/{machineId}/users/{username}/history")
    public List<Map<String, Object>> getClientUserDailyHistory(
            @PathVariable String machineId,
            @PathVariable String username,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to
    ) {
        requireSuperAdmin();
        return registryService.getClientUserDailyBreakdown(machineId, username, from, to);
    }

    @GetMapping("/clients/{machineId}/monthly-summary")
    public List<Map<String, Object>> getClientMonthlySummary(@PathVariable String machineId) {
        requireSuperAdmin();
        return registryService.getClientMonthlyTelemetrySummary(machineId);
    }

    @PostMapping("/watchdog/run")
    public Map<String, Object> runWatchdog() {
        requireSuperAdmin();
        if (watchdogScheduler == null) {
            return Map.of("success", false, "message", "Watchdog scheduler inactive");
        }
        var res = watchdogScheduler.runWatchdog(true);
        return Map.of(
                "success", true,
                "expiryAlertsSent", res.expiryAlertsSent(),
                "seatWarningsRaised", res.seatWarningsRaised(),
                "offlineAlertsRaised", res.offlineAlertsRaised(),
                "alertsDispatched", res.expiryAlertsSent() + res.seatWarningsRaised() + res.offlineAlertsRaised()
        );
    }

    @PostMapping("/clients/{machineId}/release")
    public Map<String, Object> releaseWorkstation(@PathVariable String machineId) {
        requireSuperAdmin();
        return registryService.releaseWorkstation(machineId);
    }

    @PostMapping("/clients/{machineId}/users/{username}/kick")
    public Map<String, Object> kickUser(
            @PathVariable String machineId,
            @PathVariable String username
    ) {
        requireSuperAdmin();
        return registryService.kickClientUserSession(machineId, username);
    }

    @PostMapping("/clients/{machineId}/users/{username}/lock")
    public Map<String, Object> lockUser(
            @PathVariable String machineId,
            @PathVariable String username
    ) {
        requireSuperAdmin();
        return registryService.lockClientUser(machineId, username);
    }

    @PostMapping("/clients/{machineId}/users/{username}/unlock")
    public Map<String, Object> unlockUser(
            @PathVariable String machineId,
            @PathVariable String username
    ) {
        requireSuperAdmin();
        return registryService.unlockClientUser(machineId, username);
    }

    @PostMapping("/clients/{machineId}/users/{username}/active")
    public Map<String, Object> setUserActive(
            @PathVariable String machineId,
            @PathVariable String username,
            @RequestParam(defaultValue = "true") boolean active
    ) {
        requireSuperAdmin();
        return registryService.setUserActiveStatus(machineId, username, active);
    }
}

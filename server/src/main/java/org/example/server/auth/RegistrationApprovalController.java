package org.example.server.auth;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * Unauthenticated token-gated HTTP endpoints allowing a Company Administrator to review
 * and activate/reject a self-registered user directly from Email or WhatsApp without desktop login.
 */
@RestController
@RequestMapping("/api/auth/registration")
public class RegistrationApprovalController {

    private final RegistrationApprovalLinkService linkService;

    public RegistrationApprovalController(RegistrationApprovalLinkService linkService) {
        this.linkService = linkService;
    }

    @GetMapping(value = "/review", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> review(@RequestParam(value = "token", required = false) String token) {
        var result = linkService.loadReviewPage(token);
        return htmlResponse(result);
    }

    @PostMapping(value = "/review/confirm", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> confirm(
            @RequestParam(value = "token", required = false) String token,
            @RequestParam(value = "decision", required = false) String decision,
            @RequestParam(value = "role", required = false) String role,
            @RequestParam(value = "reason", required = false) String reason
    ) {
        var result = linkService.confirmDecision(token, decision, role, reason);
        return htmlResponse(result);
    }

    private ResponseEntity<String> htmlResponse(RegistrationApprovalLinkService.WebHtmlResult result) {
        return ResponseEntity.status(result.statusCode())
                .cacheControl(CacheControl.noStore())
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .body(result.html());
    }
}

package org.example.server.showcase;

import jakarta.servlet.http.HttpServletRequest;
import org.example.server.authority.ServerResourceService;
import org.example.server.security.CurrentUser;
import org.example.server.web.BoundedUpload;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/showcase")
public class AdminShowcaseController {
    private static final long MAX_IMAGE_BYTES = 15L * 1024 * 1024; // 15MB limit
    private final ShowcaseService showcaseService;

    public AdminShowcaseController(ShowcaseService showcaseService) {
        this.showcaseService = showcaseService;
    }

    private static void requireShowcaseManageAuthority() {
        var user = CurrentUser.require();
        if ("ADMIN".equalsIgnoreCase(user.role()) || "SUPER_ADMIN".equalsIgnoreCase(user.role())) return;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getAuthorities().stream().anyMatch(a -> "SETTINGS.EDIT".equalsIgnoreCase(a.getAuthority()))) {
            return;
        }
        throw new SecurityException("Administrator or Settings authority required to modify Showcase content.");
    }

    private static String detectImageMimeType(byte[] content) {
        if (content != null && content.length >= 4) {
            // PNG: 89 50 4E 47
            if ((content[0] & 0xFF) == 0x89 && content[1] == 0x50 && content[2] == 0x4E && content[3] == 0x47) {
                return "image/png";
            }
            // JPEG: FF D8 FF
            if ((content[0] & 0xFF) == 0xFF && (content[1] & 0xFF) == 0xD8 && (content[2] & 0xFF) == 0xFF) {
                return "image/jpeg";
            }
            // WEBP: RIFF....WEBP
            if (content.length >= 12 && content[0] == 'R' && content[1] == 'I' && content[2] == 'F' && content[3] == 'F'
                    && content[8] == 'W' && content[9] == 'E' && content[10] == 'B' && content[11] == 'P') {
                return "image/webp";
            }
        }
        throw new IllegalArgumentException("Invalid or unrecognized image file header. Allowed formats: JPG, PNG, WEBP.");
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> getShowcaseForAdmin() {
        requireShowcaseManageAuthority();
        return ResponseEntity.ok(showcaseService.getShowcaseJson());
    }

    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> updateShowcase(@RequestBody String jsonPayload) {
        requireShowcaseManageAuthority();
        showcaseService.saveShowcaseJson(jsonPayload);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Showcase content published successfully."
        ));
    }

    @PostMapping(value = "/media", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> uploadMedia(
            @RequestParam(defaultValue = "machine.jpg") String filename,
            @RequestParam(defaultValue = "image/jpeg") String contentType,
            HttpServletRequest request
    ) throws IOException {
        requireShowcaseManageAuthority();
        String cleanName = filename.replaceAll("[^a-zA-Z0-9._-]", "_");
        String lower = cleanName.toLowerCase();
        if (!lower.endsWith(".jpg") && !lower.endsWith(".jpeg") && !lower.endsWith(".png") && !lower.endsWith(".webp")) {
            throw new IllegalArgumentException("Unsupported image format. Allowed formats: JPG, PNG, WEBP.");
        }

        byte[] content = BoundedUpload.read(request, MAX_IMAGE_BYTES, "Showcase image");
        String verifiedMimeType = detectImageMimeType(content);
        String resourceKey = "mach_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

        ServerResourceService.ResourceMeta meta = showcaseService.saveMedia(resourceKey, cleanName, verifiedMimeType, content);

        return ResponseEntity.ok(Map.of(
                "success", true,
                "key", resourceKey,
                "fileName", cleanName,
                "url", "/api/public/showcase/media/" + resourceKey,
                "checksum", meta.checksum()
        ));
    }

    @DeleteMapping("/media/{key}")
    public ResponseEntity<Map<String, Object>> deleteMedia(@PathVariable String key) {
        requireShowcaseManageAuthority();
        showcaseService.deleteMedia(key);
        return ResponseEntity.ok(Map.of("success", true, "message", "Media deleted"));
    }
}

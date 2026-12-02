package org.example.server.setup;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/setup")
public class SetupController {
    private final SetupService service; public SetupController(SetupService service){this.service=service;}
    @GetMapping("/status") public SetupDtos.SetupStatus status(){ return service.status(); }

    @PostMapping("/workspace")
    public ResponseEntity<?> workspace(@RequestBody SetupDtos.WorkspaceInitRequest request){
        try {
            return ResponseEntity.ok(service.initializeWorkspace(request));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", ex.getMessage()));
        }
    }

    @PostMapping("/bootstrap")
    public ResponseEntity<?> bootstrap(@RequestBody SetupDtos.BootstrapRequest request){
        try {
            return ResponseEntity.ok(service.bootstrap(request));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", ex.getMessage()));
        }
    }
}

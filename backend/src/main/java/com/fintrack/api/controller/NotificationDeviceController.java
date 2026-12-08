package com.fintrack.api.controller;

import com.fintrack.api.security.AuthenticatedUser;
import com.fintrack.api.service.notification.NotificationDeviceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("!test")
@RequestMapping("/api/v1/notifications/devices")
public class NotificationDeviceController {
    private final NotificationDeviceService devices;
    public NotificationDeviceController(NotificationDeviceService devices) { this.devices=devices; }
    public record Registration(@NotBlank @Size(max=4096) String token,
            @NotBlank @Size(max=4096) String refreshToken,@NotNull UUID bindingId) {
        @Override public String toString() { return "Registration[redacted]"; }
    }
    @PutMapping("/{installationId}")
    public ResponseEntity<Void> register(@AuthenticationPrincipal AuthenticatedUser user,@PathVariable UUID installationId,
            @Valid @RequestBody Registration body) {
        devices.register(user.id(),installationId,body.token(),body.refreshToken(),body.bindingId());
        return ResponseEntity.noContent().build();
    }
    @DeleteMapping("/{installationId}")
    public ResponseEntity<Void> revoke(@AuthenticationPrincipal AuthenticatedUser user,@PathVariable UUID installationId,
            @RequestParam UUID bindingId) {
        devices.revoke(user.id(),installationId,bindingId);return ResponseEntity.noContent().build();
    }
}

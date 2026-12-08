
package com.fintrack.api.controller.admin;

import com.fintrack.api.dto.request.admin.AdminNotificationRequest;
import com.fintrack.api.dto.response.ApiResponse;
import com.fintrack.api.dto.response.admin.AdminNotificationResponse;
import com.fintrack.api.dto.response.admin.AdminNotificationListResponse;
import com.fintrack.api.service.admin.AdminNotificationService;
import com.fintrack.api.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.Parameter;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("!test")
@RequestMapping("/api/v1/admin/notifications")
@Tag(name = "Admin Notifications")
@SecurityRequirement(name = "bearerAuth")
public class AdminNotificationController {
    private final AdminNotificationService service;

    public AdminNotificationController(AdminNotificationService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<AdminNotificationListResponse> getNotifications(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = "ANY") String targetType,
            @RequestParam(defaultValue = "ALL") String period) {
        var data = service.getNotifications(page, size, keyword, targetType, period);
        return new ApiResponse<>(true, "Notifications retrieved successfully", data, 200);
    }

    @GetMapping("/{id}")
    public ApiResponse<AdminNotificationResponse> getNotification(@PathVariable UUID id) {
        return new ApiResponse<>(true, "Notification retrieved successfully", service.getNotification(id), 200);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AdminNotificationResponse> sendNotification(
        @AuthenticationPrincipal AuthenticatedUser user,
        @Parameter(description = "Unique UUID for each notification request", required = true)
        @RequestHeader("Idempotency-Key") UUID idempotencyKey,
        @RequestBody AdminNotificationRequest request) {
    var data = service.sendNotification(user.id(), idempotencyKey, request);
    return new ApiResponse<>(true, "Notification sent successfully", data, 201);
}

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteNotification(@PathVariable UUID id) {
        service.deleteNotification(id);
    }
}

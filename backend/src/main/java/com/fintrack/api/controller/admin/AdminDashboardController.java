
package com.fintrack.api.controller.admin;

import org.springframework.web.bind.annotation.RequestParam;
import com.fintrack.api.dto.response.ApiResponse;
import com.fintrack.api.dto.response.admin.AdminDashboardResponse;
import com.fintrack.api.service.admin.AdminDashboardService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!test")
@RequestMapping("/api/v1/admin/dashboard")
@Tag(name = "Admin Dashboard")
@SecurityRequirement(name = "bearerAuth")
public class AdminDashboardController {

    private final AdminDashboardService dashboardService;

    public AdminDashboardController(
            AdminDashboardService dashboardService
    ) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    @Operation(
            summary = "Get admin dashboard statistics",
            description = "Returns system statistics, "
                    + "transaction activity, AI usage statistics "
                    + "and recently registered users."
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "Dashboard retrieved successfully"
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "401",
                    description = "Authentication required"
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "Admin permission required"
            )
    })

public ApiResponse<AdminDashboardResponse> getDashboard(
        @RequestParam(name = "period", defaultValue = "7d")
        String period
) {
    AdminDashboardResponse data =
            dashboardService.getDashboard(period);

    return new ApiResponse<>(
            true,
            "Admin dashboard retrieved successfully",
            data,
            200
    );
}
}

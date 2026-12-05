
package com.fintrack.api.controller.admin;

import com.fintrack.api.dto.response.admin.AdminUserActivityResponse;
import java.util.List;
import com.fintrack.api.dto.response.admin.AdminUserDetailResponse;
import org.springframework.web.bind.annotation.PathVariable;
import java.util.UUID;

import com.fintrack.api.dto.response.ApiResponse;
import com.fintrack.api.dto.response.admin.AdminUserListResponse;
import com.fintrack.api.service.admin.AdminUserService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!test")
@RequestMapping("/api/v1/admin/users")
@Tag(
        name = "Admin User Management",
        description = "Admin APIs for managing users"
)
@SecurityRequirement(name = "bearerAuth")
public class AdminUserController {

    private final AdminUserService userService;

    public AdminUserController(
            AdminUserService userService
    ) {
        this.userService = userService;
    }

    @GetMapping
    @Operation(
            summary = "Get admin user list",
            description = """
                    Retrieve a paginated list of users
                    with keyword search and status filtering.
                    """
    )
    public ApiResponse<AdminUserListResponse> getUsers(

            @Parameter(description = "Page index, starting from 0")
            @RequestParam(name = "page", defaultValue = "0")
            int page,

            @Parameter(description = "Number of users per page")
            @RequestParam(name = "size", defaultValue = "10")
            int size,

            @Parameter(description = "Search by username, display name or email")
            @RequestParam(name = "keyword", defaultValue = "")
            String keyword,

            @Parameter(description = "ALL, ACTIVE, LOCKED or DISABLED")
            @RequestParam(name = "status", defaultValue = "ALL")
            String status
    ) {

        AdminUserListResponse data =
                userService.getUsers(
                        page,
                        size,
                        keyword,
                        status
                );

        return new ApiResponse<>(
                true,
                "Admin user list retrieved successfully",
                data,
                200
        );
    }


    @GetMapping("/{id}")
    @Operation(
            summary = "Get admin user details",
            description = """
                    Retrieve account information and
                    activity statistics for a specific user.
                    """
    )
    public ApiResponse<AdminUserDetailResponse> getUserById(
            @Parameter(description = "User UUID")
            @PathVariable("id") UUID id
    ) {
        AdminUserDetailResponse data =
                userService.getUserById(id);

        return new ApiResponse<>(
                true,
                "Admin user details retrieved successfully",
                data,
                200
        );
    }

    @GetMapping("/{id}/activities")
    @Operation(
            summary = "Get recent user activities",
            description = """
                    Retrieve the 10 most recent activities
                    of a specific user without exposing
                    private financial information.
                    """
    )
    public ApiResponse<List<AdminUserActivityResponse>>
            getRecentActivities(
                    @Parameter(description = "User UUID")
                    @PathVariable("id") UUID id
            ) {

        List<AdminUserActivityResponse> data =
                userService.getRecentActivities(id);

        return new ApiResponse<>(
                true,
                "Recent user activities retrieved successfully",
                data,
                200
        );
    }
}

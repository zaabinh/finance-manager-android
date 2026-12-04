
package com.fintrack.api.controller.admin;

import com.fintrack.api.dto.request.admin.AdminDefaultCategoryRequest;
import com.fintrack.api.dto.response.ApiResponse;
import com.fintrack.api.dto.response.admin.AdminDefaultCategoryResponse;
import com.fintrack.api.dto.response.admin.AdminDefaultCategoryListResponse;
import com.fintrack.api.service.admin.AdminDefaultCategoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("!test")
@RequestMapping("/api/v1/admin/default-categories")
@Tag(name = "Admin Default Categories")
@SecurityRequirement(name = "bearerAuth")
public class AdminDefaultCategoryController {

    private final AdminDefaultCategoryService service;

    public AdminDefaultCategoryController(AdminDefaultCategoryService service) {
        this.service = service;
    }
    @GetMapping
    @Operation(summary = "Get default categories")

public ApiResponse<AdminDefaultCategoryListResponse> getCategories(
        @RequestParam(name = "page", defaultValue = "0") int page,
        @RequestParam(name = "size", defaultValue = "10") int size,
        @RequestParam(name = "keyword", defaultValue = "") String keyword,
        @RequestParam(name = "categoryType", defaultValue = "ALL") String categoryType) {
    var data = service.getCategories(page, size, keyword, categoryType);
    return new ApiResponse<>(true, "Default categories retrieved successfully", data, 200);
}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create default category")
    public ApiResponse<AdminDefaultCategoryResponse> createCategory(
            @RequestBody AdminDefaultCategoryRequest request) {
        var data = service.createCategory(request);
        return new ApiResponse<>(true, "Default category created successfully", data, 201);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update default category")
    public ApiResponse<AdminDefaultCategoryResponse> updateCategory(
            @PathVariable("id") UUID id, @RequestBody AdminDefaultCategoryRequest request) {
        var data = service.updateCategory(id, request);
        return new ApiResponse<>(true, "Default category updated successfully", data, 200);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete default category")
    public void deleteCategory(@PathVariable("id") UUID id) {
        service.deleteCategory(id);
    }
}

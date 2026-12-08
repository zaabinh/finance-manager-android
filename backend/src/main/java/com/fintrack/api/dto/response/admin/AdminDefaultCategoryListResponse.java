package com.fintrack.api.dto.response.admin;

import java.util.List;

public record AdminDefaultCategoryListResponse(
        List<AdminDefaultCategoryResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {}
package com.fintrack.api.dto.request.admin;

public record AdminDefaultCategoryRequest(
        String name,
        String categoryType,
        String iconKey,
        String colorHex
) {}
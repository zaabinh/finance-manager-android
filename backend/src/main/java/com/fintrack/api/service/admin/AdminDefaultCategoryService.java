
package com.fintrack.api.service.admin;

import com.fintrack.api.dto.request.admin.AdminDefaultCategoryRequest;
import com.fintrack.api.dto.response.admin.AdminDefaultCategoryResponse;
import com.fintrack.api.dto.response.admin.AdminDefaultCategoryListResponse;
import com.fintrack.api.repository.admin.AdminDefaultCategoryRepository;
import com.fintrack.api.service.category.CategoryService;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!test")
public class AdminDefaultCategoryService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> VALID_TYPES = Set.of("EXPENSE", "INCOME");
    private final AdminDefaultCategoryRepository repository;

    public AdminDefaultCategoryService(AdminDefaultCategoryRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)

public AdminDefaultCategoryListResponse getCategories(
        int page, int size, String keyword, String categoryType) {
    if (page < 0) throw badRequest("Page must be greater than or equal to 0");
    if (size < 1 || size > MAX_PAGE_SIZE)
        throw badRequest("Page size must be between 1 and 100");

    String search = keyword == null ? "" : keyword.strip();
    search = Normalizer.normalize(search, Normalizer.Form.NFC);
    if (search.length() > 200)
        throw badRequest("Keyword must not exceed 200 characters");

    String type = categoryType == null || categoryType.isBlank()
            ? "ALL" : categoryType.strip().toUpperCase(Locale.ROOT);

    if (!"ALL".equals(type) && !VALID_TYPES.contains(type))
        throw badRequest("Invalid category type filter");

    long total = repository.countCategories(search, type);
    int totalPages = Math.toIntExact(total / size + (total % size == 0 ? 0 : 1));
    long offset = (long) page * size;

    List<AdminDefaultCategoryResponse> items = offset >= total
            ? List.of() : repository.getCategories(search, type, size, offset);

    return new AdminDefaultCategoryListResponse(items, page, size, total, totalPages);
}

    @Transactional
    public AdminDefaultCategoryResponse createCategory(AdminDefaultCategoryRequest request) {
        var data = validateRequest(request);

        try {
            return repository.createCategory(data.name(), data.categoryType(), data.iconKey(), data.colorHex());
        } catch (DuplicateKeyException e) {
            throw nameConflict();
        }
    }

    @Transactional
    public AdminDefaultCategoryResponse updateCategory(UUID id, AdminDefaultCategoryRequest request) {
        var data = validateRequest(request);

        try {
            return repository.updateCategory(id, data.name(), data.categoryType(), data.iconKey(), data.colorHex())
                    .orElseThrow(this::notFound);
        } catch (DuplicateKeyException e) {
            throw nameConflict();
        }
    }

    @Transactional
    public void deleteCategory(UUID id) {
        if (!repository.deleteCategory(id)) throw notFound();
    }

    private AdminDefaultCategoryRequest validateRequest(AdminDefaultCategoryRequest request) {
        if (request == null) throw badRequest("Request body is required");

        String name = request.name() == null ? "" : request.name().strip();
        name = Normalizer.normalize(name, Normalizer.Form.NFC);

        if (name.isBlank() || name.length() > 100)
            throw badRequest("Category name must contain between 1 and 100 characters");

        String type = request.categoryType() == null ? ""
                : request.categoryType().strip().toUpperCase(Locale.ROOT);

        if (!VALID_TYPES.contains(type))
            throw badRequest("Category type must be EXPENSE or INCOME");

        String iconKey = request.iconKey() == null ? "" : request.iconKey().strip();

        if (!CategoryService.ICON_KEYS.contains(iconKey) || "image_placeholder".equals(iconKey))
        throw badRequest("Invalid category icon");

        String colorHex = request.colorHex();

        if (colorHex != null) {
            colorHex = colorHex.strip().toUpperCase(Locale.ROOT);
            if (!colorHex.matches("^#[0-9A-F]{6}$"))
                throw badRequest("Color must follow the #RRGGBB format");
        }

        return new AdminDefaultCategoryRequest(name, type, iconKey, colorHex);
    }

    private AppException badRequest(String message) {
        return new AppException(HttpStatus.BAD_REQUEST, ErrorCode.BAD_REQUEST, message);
    }

    private AppException notFound() {
        return new AppException(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, "Default category not found");
    }

    private AppException nameConflict() {
        return new AppException(HttpStatus.CONFLICT, ErrorCode.CATEGORY_NAME_CONFLICT,
                "Default category name already exists in this type");
    }
}

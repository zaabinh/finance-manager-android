
package com.fintrack.api.service.admin;

import com.fintrack.api.dto.response.admin.AdminUserActivityResponse;
import com.fintrack.api.dto.response.admin.AdminUserDetailResponse;
import java.util.UUID;

import com.fintrack.api.dto.response.admin.AdminUserResponse;
import com.fintrack.api.dto.response.admin.AdminUserListResponse;
import com.fintrack.api.repository.admin.AdminUserRepository;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!test")
public class AdminUserService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_KEYWORD_LENGTH = 200;

    private static final Set<String> VALID_STATUSES =
            Set.of("ALL", "ACTIVE", "LOCKED", "DISABLED");

    private final AdminUserRepository repository;

    public AdminUserService(AdminUserRepository repository) {
        this.repository = repository;
    }

    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public AdminUserListResponse getUsers(
            int page,
            int size,
            String keyword,
            String status
    ) {
        validatePagination(page, size);

        String normalizedKeyword =
                normalizeKeyword(keyword);

        String normalizedStatus =
                normalizeStatus(status);

        long totalElements = repository.countUsers(
                normalizedKeyword,
                normalizedStatus
        );

        int totalPages = Math.toIntExact(
                totalElements / size
                + (totalElements % size == 0 ? 0 : 1)
        );

        long offset = (long) page * size;

        List<AdminUserResponse> items =
                offset >= totalElements
                ? List.of()
                : repository.getUsers(
                        normalizedKeyword,
                        normalizedStatus,
                        size,
                        offset
                );

        return new AdminUserListResponse(
                items,
                page,
                size,
                totalElements,
                totalPages
        );
    }

    private void validatePagination(
            int page,
            int size
    ) {
        if (page < 0) {
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    ErrorCode.BAD_REQUEST,
                    "Page must be greater than or equal to 0"
            );
        }

        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    ErrorCode.BAD_REQUEST,
                    "Page size must be between 1 and 100"
            );
        }
    }

    private String normalizeKeyword(String keyword) {

        String normalized = keyword == null
                ? ""
                : keyword.strip();

        if (normalized.length() > MAX_KEYWORD_LENGTH) {
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    ErrorCode.BAD_REQUEST,
                    "Keyword must not exceed 200 characters"
            );
        }

        return normalized;
    }

    private String normalizeStatus(String status) {

        String normalized =
                status == null || status.isBlank()
                ? "ALL"
                : status.strip().toUpperCase(Locale.ROOT);

        if (!VALID_STATUSES.contains(normalized)) {
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    ErrorCode.BAD_REQUEST,
                    "Invalid user status"
            );
        }

        return normalized;
    }


    @Transactional(readOnly = true)
    public AdminUserDetailResponse getUserById(UUID userId) {
        return repository.findUserById(userId)
                .orElseThrow(() -> new AppException(
                        HttpStatus.NOT_FOUND,
                        ErrorCode.NOT_FOUND,
                        "User not found"
                ));
    }


    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public List<AdminUserActivityResponse> getRecentActivities(
            UUID userId
    ) {
        if (!repository.existsUserById(userId)) {
            throw new AppException(
                    HttpStatus.NOT_FOUND,
                    ErrorCode.NOT_FOUND,
                    "User not found"
            );
        }

        return repository.getRecentActivities(userId);
    }
}

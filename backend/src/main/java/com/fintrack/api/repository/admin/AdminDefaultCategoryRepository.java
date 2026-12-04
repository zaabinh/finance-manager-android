
package com.fintrack.api.repository.admin;

import com.fintrack.api.dto.response.admin.AdminDefaultCategoryResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
@Profile("!test")
public class AdminDefaultCategoryRepository {

    private final JdbcTemplate jdbc;

    private static final String COLUMNS =
            "id, name, category_type, icon_key, color_hex, sort_order, created_at, updated_at";

    private static final String FILTER_SQL = """
            FROM fintrack.default_categories
            WHERE archived_at IS NULL
              AND (? = '' OR STRPOS(LOWER(name), LOWER(?)) > 0)
              AND (? = 'ALL' OR category_type = ?)
            """;

    private static final RowMapper<AdminDefaultCategoryResponse> ROW_MAPPER =
            (rs, rowNum) -> new AdminDefaultCategoryResponse(
                    rs.getObject("id", UUID.class),
                    rs.getString("name"),
                    rs.getString("category_type"),
                    rs.getString("icon_key"),
                    rs.getString("color_hex"),
                    rs.getInt("sort_order"),
                    rs.getTimestamp("created_at").toInstant(),
                    rs.getTimestamp("updated_at").toInstant()
            );

    public AdminDefaultCategoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<AdminDefaultCategoryResponse> getCategories(
        String keyword, String categoryType, int size, long offset) {
    String sql = "SELECT " + COLUMNS + "\n" + FILTER_SQL + """
            ORDER BY CASE WHEN LOWER(TRIM(name)) IN ('khác', 'thu nhập khác') THEN 1 ELSE 0 END,
            sort_order, id
            LIMIT ? OFFSET ?
            """;
    return jdbc.query(sql, ROW_MAPPER,
            keyword, keyword, categoryType, categoryType, size, offset);
}

public long countCategories(String keyword, String categoryType) {
    Long total = jdbc.queryForObject(
            "SELECT COUNT(*)\n" + FILTER_SQL, Long.class,
            keyword, keyword, categoryType, categoryType);
    return total == null ? 0L : total;
}

    public Optional<AdminDefaultCategoryResponse> findById(UUID id) {
        String sql = "SELECT " + COLUMNS + """
                 FROM fintrack.default_categories
                 WHERE id = ? AND archived_at IS NULL
                """;
        return jdbc.query(sql, ROW_MAPPER, id).stream().findFirst();
    }

    public AdminDefaultCategoryResponse createCategory(
            String name, String categoryType, String iconKey, String colorHex) {
        String sql = """
                INSERT INTO fintrack.default_categories
                    (name, category_type, icon_key, color_hex, sort_order)
                SELECT ?, ?, ?, ?, COALESCE(MAX(sort_order), -1) + 1
                FROM fintrack.default_categories
                RETURNING
                """ + COLUMNS;
        return jdbc.queryForObject(sql, ROW_MAPPER, name, categoryType, iconKey, colorHex);
    }

    public Optional<AdminDefaultCategoryResponse> updateCategory(
            UUID id, String name, String categoryType, String iconKey, String colorHex) {
        String sql = """
                UPDATE fintrack.default_categories
                SET name = ?, category_type = ?, icon_key = ?,
                    color_hex = ?, updated_at = now()
                WHERE id = ? AND archived_at IS NULL
                RETURNING
                """ + COLUMNS;
        return jdbc.query(sql, ROW_MAPPER, name, categoryType, iconKey, colorHex, id)
                .stream().findFirst();
    }

    public boolean deleteCategory(UUID id) {
        String sql = """
                UPDATE fintrack.default_categories
                SET archived_at = now(), updated_at = now()
                WHERE id = ? AND archived_at IS NULL
                """;
        return jdbc.update(sql, id) > 0;
    }
}

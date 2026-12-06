package com.fintrack.api;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.fintrack.api.service.category.CategorySeedService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class CategorySeedServiceTest {
    private final JdbcTemplate jdbc=mock(JdbcTemplate.class);
    private final UUID owner=UUID.randomUUID();
    @Test void markerPreventsReseedingEvenWhenAllCategoriesAreArchived() {
        when(jdbc.queryForObject(contains("FOR UPDATE"),eq(Boolean.class),eq(owner))).thenReturn(true);
        new CategorySeedService(jdbc).initialize(owner);
        verify(jdbc,never()).update(contains("INSERT INTO fintrack.categories"),eq(owner));
        verify(jdbc,never()).queryForObject(contains("EXISTS"),eq(Boolean.class),eq(owner));
    }
    @Test void existingUserCategoriesArePreserved() {
        when(jdbc.queryForObject(contains("FOR UPDATE"),eq(Boolean.class),eq(owner))).thenReturn(false);
        when(jdbc.queryForObject(contains("EXISTS"),eq(Boolean.class),eq(owner))).thenReturn(true);
        new CategorySeedService(jdbc).initialize(owner);
        verify(jdbc,never()).update(contains("INSERT INTO fintrack.categories"),eq(owner));
        verify(jdbc).update(contains("SET categories_initialized=true"),eq(owner));
    }
    @Test void newUserReceivesActiveDefaultCategories() {
        when(jdbc.queryForObject(anyString(),eq(Boolean.class),eq(owner))).thenReturn(false);
        new CategorySeedService(jdbc).initialize(owner);
        verify(jdbc).update(argThat(sql ->
        sql.contains("INSERT INTO fintrack.categories")
        && sql.contains("FROM fintrack.default_categories")
        && sql.contains("WHERE archived_at IS NULL")),eq(owner));
        verify(jdbc).update(contains("SET categories_initialized=true"),eq(owner));
    }
}

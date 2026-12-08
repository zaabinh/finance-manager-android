
package com.fintrack.api.dto.response.admin;

import java.time.Instant;

public record AdminUserActivityResponse(
        String activityType,
        Instant activityAt
) {}

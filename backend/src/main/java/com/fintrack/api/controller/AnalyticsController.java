package com.fintrack.api.controller;

import com.fintrack.api.dto.response.analytics.AnalyticsResponse;
import com.fintrack.api.security.AuthenticatedUser;
import com.fintrack.api.service.analytics.AnalyticsService;
import com.fintrack.api.service.finance.FinanceSupport;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("!test")
@RequestMapping("/api/v1/analytics")
@io.swagger.v3.oas.annotations.tags.Tag(name = "Analytics")
@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
public class AnalyticsController {
    private final AnalyticsService analytics;
    public AnalyticsController(AnalyticsService analytics) { this.analytics = analytics; }

    @GetMapping
    @io.swagger.v3.oas.annotations.Operation(summary = "Monthly financial report and spending analytics",
            description = "Optional month=YYYY-MM. Defaults to the user's current local month.",
            parameters = @io.swagger.v3.oas.annotations.Parameter(name = "month", example = "2026-12",
                    in = io.swagger.v3.oas.annotations.enums.ParameterIn.QUERY,
                    schema = @io.swagger.v3.oas.annotations.media.Schema(type = "string", pattern = "[0-9]{4}-[0-9]{2}")))
    public AnalyticsResponse get(@AuthenticationPrincipal AuthenticatedUser user,
                                 @io.swagger.v3.oas.annotations.Parameter(hidden = true) @RequestParam MultiValueMap<String, String> query) {
        if (query.keySet().stream().anyMatch(key -> !"month".equals(key))
                || (query.containsKey("month") && query.get("month").size() != 1))
            throw FinanceSupport.badRequest("Only one optional month query is supported");
        return analytics.get(user.id(), query.getFirst("month"));
    }
}
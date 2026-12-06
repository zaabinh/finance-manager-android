package com.fintrack.api;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.fintrack.api.controller.AnalyticsController;
import com.fintrack.api.dto.response.analytics.AnalyticsResponse;
import com.fintrack.api.dto.response.analytics.AnalyticsResponse.*;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import com.fintrack.api.exception.GlobalExceptionHandler;
import com.fintrack.api.security.AuthenticatedUser;
import com.fintrack.api.service.analytics.AnalyticsService;
import com.fintrack.api.service.finance.FinanceSupport;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.bind.support.WebDataBinderFactory;

class AnalyticsControllerTest {
    AnalyticsService service = mock(AnalyticsService.class);
    UUID user = UUID.randomUUID();
    MockMvc mvc;

    @BeforeEach void setup() {
        var principal = mock(AuthenticatedUser.class);
        when(principal.id()).thenReturn(user);
        mvc = MockMvcBuilders.standaloneSetup(new AnalyticsController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new HandlerMethodArgumentResolver() {
                    public boolean supportsParameter(MethodParameter p) { return p.getParameterType() == AuthenticatedUser.class; }
                    public Object resolveArgument(MethodParameter p, ModelAndViewContainer m, NativeWebRequest r, WebDataBinderFactory f) { return principal; }
                }).build();
    }

    @Test void passesOnlyPrincipalOwnerAndOptionalMonth() throws Exception {
        mvc.perform(get("/api/v1/analytics")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/analytics").param("month", "2027-01"))
                .andExpect(status().isOk());

        verify(service).get(user, null);
        verify(service).get(user, "2027-01");
    }

    @Test void rejectsUnknownAndDuplicateQueriesBeforeCallingService() throws Exception {
        for (String field : List.of("userId", "walletId", "year", "limit", "status"))
            mvc.perform(get("/api/v1/analytics").param(field, "anything"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("errorCode").value("BAD_REQUEST"));

        mvc.perform(get("/api/v1/analytics").param("month", "2026-12", "2027-01"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test void returnsMonthlyReportJson() throws Exception {
        UUID categoryId = UUID.randomUUID();
        var response = new AnalyticsResponse("2026-12", "Asia/Ho_Chi_Minh", "VND",
                Instant.parse("2026-12-05T00:00:00Z"), true,
                new MonthlyFlow(15_000_000, 10_000_000, 5_000_000),
                new Comparison("2026-11", new MonthlyFlow(10_000_000, 8_000_000, 2_000_000),
                        new BigDecimal("50.00"), new BigDecimal("25.00")),
                List.of(new CategoryExpense(categoryId, "Ăn uống", "food", "#246B43",
                        false, 10_000_000, new BigDecimal("100.00"))),
                List.of(), null, List.of());

        when(service.get(user, "2026-12")).thenReturn(response);

        mvc.perform(get("/api/v1/analytics").param("month", "2026-12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2026-12"))
                .andExpect(jsonPath("$.timeZone").value("Asia/Ho_Chi_Minh"))
                .andExpect(jsonPath("$.currencyCode").value("VND"))
                .andExpect(jsonPath("$.currentMonth").value(true))
                .andExpect(jsonPath("$.monthlyFlow.incomeMinor").value(15_000_000))
                .andExpect(jsonPath("$.monthlyFlow.expenseMinor").value(10_000_000))
                .andExpect(jsonPath("$.monthlyFlow.netDifferenceMinor").value(5_000_000))
                .andExpect(jsonPath("$.comparison.previousMonth").value("2026-11"))
                .andExpect(jsonPath("$.comparison.incomeChangePercent").value(50.0))
                .andExpect(jsonPath("$.comparison.expenseChangePercent").value(25.0))
                .andExpect(jsonPath("$.categories[0].categoryId").value(categoryId.toString()))
                .andExpect(jsonPath("$.categories[0].name").value("Ăn uống"))
                .andExpect(jsonPath("$.categories[0].sharePercent").value(100.0))
                .andExpect(jsonPath("$.weeks").isArray())
                .andExpect(jsonPath("$.budgets").isArray());
    }

    @Test void returnsBadRequestForInvalidMonth() throws Exception {
        when(service.get(user, "2026-13"))
                .thenThrow(FinanceSupport.badRequest("Invalid month"));

        mvc.perform(get("/api/v1/analytics").param("month", "2026-13"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));
    }

    @Test void keepsStandardOverflowErrorEnvelope() throws Exception {
        when(service.get(user, null)).thenThrow(new AppException(
                HttpStatus.UNPROCESSABLE_ENTITY, ErrorCode.FINANCE_AMOUNT_OVERFLOW, "Amount overflow"));

        mvc.perform(get("/api/v1/analytics"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("FINANCE_AMOUNT_OVERFLOW"));
    }
}
package com.fintrack.api;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fintrack.api.config.AuthProperties;
import com.fintrack.api.config.SecurityConfig;
import com.fintrack.api.controller.admin.AdminDashboardController;
import com.fintrack.api.dto.response.admin.AdminDashboardResponse;
import com.fintrack.api.entity.enums.UserRole;
import com.fintrack.api.entity.enums.UserStatus;
import com.fintrack.api.repository.UserRepository;
import com.fintrack.api.security.CustomUserDetailsService;
import com.fintrack.api.security.JwtAuthenticationFilter;
import com.fintrack.api.security.SecurityErrorWriter;
import com.fintrack.api.service.admin.AdminDashboardService;
import com.fintrack.api.service.auth.TokenService;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Real staging authorization chain and signed JWTs; database-backed data access is isolated. */
@WebMvcTest(AdminDashboardController.class)
@ActiveProfiles("staging")
@Import({SecurityConfig.class, SecurityErrorWriter.class, JwtAuthenticationFilter.class,
        AdminSecurityTest.JwtFixture.class})
class AdminSecurityTest {
    @MockitoBean UserRepository users;
    @MockitoBean AdminDashboardService dashboard;
    @Autowired MockMvc mvc;
    @Autowired TokenService tokens;

    @Test
    void anonymousCannotReadAdminDashboard() throws Exception {
        mvc.perform(get("/api/v1/admin/dashboard"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));
        verifyNoInteractions(dashboard);
    }

    @Test
    void authenticatedUserCannotReadAdminDashboardEvenWithAdminClaim() throws Exception {
        // Current database role controls access, including after an administrator is demoted.
        String access = accessToken(UserRole.USER, UserRole.ADMIN);
        mvc.perform(get("/api/v1/admin/dashboard").header("Authorization", "Bearer " + access))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));
        verifyNoInteractions(dashboard);
    }

    @Test
    void administratorCanReadRealDashboardEndpoint() throws Exception {
        var response = new AdminDashboardResponse(
                new AdminDashboardResponse.Statistics(2, 3, 4, 5), null,
                List.of(), null, List.of(), Instant.parse("2026-12-01T00:00:00Z"));
        when(dashboard.getDashboard("7d")).thenReturn(response);

        mvc.perform(get("/api/v1/admin/dashboard")
                        .header("Authorization", "Bearer " + accessToken(UserRole.ADMIN, UserRole.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.statistics.totalUsers").value(2));
        verify(dashboard).getDashboard("7d");
    }

    private String accessToken(UserRole databaseRole, UserRole tokenRole) {
        UUID id = UUID.randomUUID();
        when(users.findById(id)).thenReturn(Optional.of(new UserRepository.UserRecord(
                id, "synthetic-user", "synthetic@example.com", "unused-password-hash",
                UserStatus.ACTIVE, databaseRole, null, false, true)));
        return tokens.createAccessToken(id, tokenRole);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class JwtFixture {
        @Bean
        TokenService tokens(UserRepository users, Clock clock) throws Exception {
            RSAKey key = new RSAKeyGenerator(2048).keyID("admin-security-test").generate();
            var encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
            var decoder = NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey()).build();
            var properties = new AuthProperties("admin-security-test", Duration.ofMinutes(15),
                    Duration.ofDays(30), Duration.ofMinutes(10), null, null, Duration.ofSeconds(20));
            decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.issuer()));
            return new TokenService(new CustomUserDetailsService(users), encoder, decoder, properties, clock);
        }
    }
}

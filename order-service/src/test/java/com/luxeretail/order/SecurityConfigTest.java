package com.luxeretail.order;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitWebConfig(classes = {
    SecurityConfig.class,
    SecurityConfigTest.WebConfig.class
})
@TestPropertySource(properties = {
    "JWT_SECRET=b3JkZXItc2VjcmV0LWtleS1hdC1sZWFzdC0zMi1ieXRlIQ==",
    "CORS_ALLOWED_ORIGINS=http://localhost:5173, http://127.0.0.1:5173"
})
class SecurityConfigTest {

    private static final String TEST_SECRET = "b3JkZXItc2VjcmV0LWtleS1hdC1sZWFzdC0zMi1ieXRlIQ==";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    @Qualifier("orderCorsSource")
    private CorsConfigurationSource corsConfigurationSource;

    private MockMvc mvc;

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import(ProbeController.class)
    static class WebConfig {
    }

    @RestController
    static class ProbeController {
        @GetMapping("/actuator/health")
        String health() {
            return "UP";
        }

        @GetMapping("/api/orders")
        String listOrders(@AuthenticationPrincipal Jwt jwt) {
            return jwt.getSubject();
        }

        @PostMapping("/api/orders")
        String createOrder() {
            return "CREATED";
        }

        @GetMapping("/api/orders/admin/all")
        String adminAll() {
            return "ADMIN_ORDERS";
        }

        @PatchMapping("/api/orders/admin/123/status")
        String adminPatch() {
            return "PATCHED";
        }

        @GetMapping("/api/private")
        String privateRoute() {
            return "NOPE";
        }
    }

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders
            .webAppContextSetup(context)
            .apply(springSecurity())
            .build();
    }

    @Test
    void publicAndAuthenticatedAndAdminRoutesEnforcedStatelessly() throws Exception {
        mvc.perform(get("/actuator/health"))
            .andExpect(status().isOk());

        mvc.perform(options("/api/orders")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "POST"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));

        mvc.perform(get("/api/orders"))
            .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/orders"))
            .andExpect(status().isUnauthorized());

        String customerJwt = signToken(UUID.randomUUID().toString(), "CUSTOMER", "luxeretail", "luxeretail-api", 600);
        String adminJwt = signToken(UUID.randomUUID().toString(), "ADMIN", "luxeretail", "luxeretail-api", 600);

        mvc.perform(get("/api/orders").header("Authorization", "Bearer " + customerJwt))
            .andExpect(status().isOk())
            .andExpect(request -> assertNull(request.getRequest().getSession(false)));

        mvc.perform(post("/api/orders").header("Authorization", "Bearer " + customerJwt))
            .andExpect(status().isOk())
            .andExpect(request -> assertNull(request.getRequest().getSession(false)));

        mvc.perform(get("/api/orders/admin/all").header("Authorization", "Bearer " + customerJwt))
            .andExpect(status().isForbidden());

        mvc.perform(get("/api/orders/admin/all").header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isOk());

        mvc.perform(patch("/api/orders/admin/123/status").header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isOk());

        mvc.perform(get("/api/private").header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isForbidden());
    }

    @Test
    void jwtDecoderRejectsInvalidClaimsAndCorsConfigParsesOrigins() throws Exception {
        String validToken = signToken(UUID.randomUUID().toString(), "CUSTOMER", "luxeretail", "luxeretail-api", 600);
        assertEquals("CUSTOMER", jwtDecoder.decode(validToken).getClaimAsString("role"));

        String wrongRole = signToken(UUID.randomUUID().toString(), "GUEST", "luxeretail", "luxeretail-api", 600);
        assertThrows(JwtException.class, () -> jwtDecoder.decode(wrongRole));

        String badSub = signToken("not-a-uuid", "CUSTOMER", "luxeretail", "luxeretail-api", 600);
        assertThrows(JwtException.class, () -> jwtDecoder.decode(badSub));

        String wrongAudience = signToken(UUID.randomUUID().toString(), "CUSTOMER", "luxeretail", "other-api", 600);
        assertThrows(JwtException.class, () -> jwtDecoder.decode(wrongAudience));

        String wrongIssuer = signToken(UUID.randomUUID().toString(), "CUSTOMER", "other-issuer", "luxeretail-api", 600);
        assertThrows(JwtException.class, () -> jwtDecoder.decode(wrongIssuer));

        String expired = signToken(UUID.randomUUID().toString(), "CUSTOMER", "luxeretail", "luxeretail-api", -60);
        assertThrows(JwtException.class, () -> jwtDecoder.decode(expired));

        CorsConfiguration cors = corsConfigurationSource.getCorsConfiguration(
            new MockHttpServletRequest("GET", "/api/orders")
        );
        assertNotNull(cors);
        assertTrue(cors.getAllowedOrigins().contains("http://localhost:5173"));
        assertTrue(cors.getAllowedOrigins().contains("http://127.0.0.1:5173"));
        assertNull(cors.getAllowCredentials());
    }

    private String signToken(String sub, String role, String iss, String aud, long ttlSeconds) throws Exception {
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        long exp = Instant.now().getEpochSecond() + ttlSeconds;
        String header = enc.encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = enc.encodeToString((
            "{\"iss\":\"" + iss + "\",\"sub\":\"" + sub + "\",\"aud\":[\"" + aud + "\"]," +
            "\"role\":\"" + role + "\",\"exp\":" + exp + "}"
        ).getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(Base64.getDecoder().decode(TEST_SECRET), "HmacSHA256"));
        String sig = enc.encodeToString(mac.doFinal((header + "." + payload).getBytes(StandardCharsets.UTF_8)));
        return header + "." + payload + "." + sig;
    }
}

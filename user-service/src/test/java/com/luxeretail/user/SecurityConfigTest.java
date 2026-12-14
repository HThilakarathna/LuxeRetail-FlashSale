package com.luxeretail.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitWebConfig(classes = {
    SecurityConfig.class,
    SecurityConfigTest.WebConfig.class
})
@TestPropertySource(properties = {
    "JWT_SECRET=dXNlci1zZXJ2aWNlLWp3dC1zZWNyZXQtMzItYnl0ZXMhIQ==",
    "CORS_ALLOWED_ORIGINS=http://localhost:5173, http://127.0.0.1:5173"
})
class SecurityConfigTest {

    private static final String TEST_SECRET = Base64.getEncoder()
        .encodeToString("user-service-jwt-secret-32-bytes!!".getBytes(StandardCharsets.UTF_8));

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import(ProbeController.class)
    static class WebConfig {
    }

    @RestController
    static class ProbeController {

        @PostMapping("/api/users/login")
        String login() {
            return "OK";
        }

        @PostMapping("/api/users/register")
        String register() {
            return "OK";
        }

        @GetMapping("/api/users/me")
        String me() {
            return "ME";
        }

        @PutMapping("/api/users/me")
        String updateMe() {
            return "UPDATED";
        }

        @GetMapping("/api/users/admin/all")
        String adminAll() {
            return "ADMIN_USERS";
        }

        @GetMapping("/actuator/health")
        String health() {
            return "UP";
        }

        @PostMapping("/api/private")
        String privateEndpoint() {
            return "PRIVATE";
        }

        @GetMapping("/api/private")
        String privateGetEndpoint() {
            return "PRIVATE";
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
    void loginEndpointIsAllowed() throws Exception {
        mvc.perform(post("/api/users/login"))
                .andExpect(status().isOk());
    }

    @Test
    void registerEndpointIsAllowed() throws Exception {
        mvc.perform(post("/api/users/register"))
                .andExpect(status().isOk());
    }

    @Test
    void healthEndpointIsAllowed() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    @Test
    void privateEndpointWithoutCsrfIsBlocked() throws Exception {
        mvc.perform(post("/api/private"))
                .andExpect(status().isForbidden());
    }

    @Test
    void privateEndpointWithCsrfIsStillBlocked() throws Exception {
        mvc.perform(post("/api/private").with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void jwtProtectedUserAndAdminRoutesAndCorsAreEnforcedStatelessly() throws Exception {
        mvc.perform(options("/api/users/me")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "GET"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));

        mvc.perform(get("/api/users/me"))
            .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/private"))
            .andExpect(status().isForbidden());

        JwtService jwtService = new JwtService(TEST_SECRET);
        String customerToken = jwtService.generateToken(UUID.randomUUID().toString(), "cust@example.com", "CUSTOMER");
        String adminToken = jwtService.generateToken(UUID.randomUUID().toString(), "admin@example.com", "ADMIN");

        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + customerToken))
            .andExpect(status().isOk())
            .andExpect(request -> assertNull(request.getRequest().getSession(false)));

        mvc.perform(put("/api/users/me").header("Authorization", "Bearer " + customerToken))
            .andExpect(status().isOk());

        mvc.perform(get("/api/users/admin/all").header("Authorization", "Bearer " + customerToken))
            .andExpect(status().isForbidden());

        mvc.perform(get("/api/users/admin/all").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());
    }
}
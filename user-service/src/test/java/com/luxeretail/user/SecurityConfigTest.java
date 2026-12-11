package com.luxeretail.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitWebConfig(classes = {
    SecurityConfig.class,
    SecurityConfigTest.WebConfig.class
})
class SecurityConfigTest {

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

        @GetMapping("/actuator/health")
        String health() {
            return "UP";
        }

        @PostMapping("/api/private")
        String privateEndpoint() {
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
}
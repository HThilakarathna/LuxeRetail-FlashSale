package com.luxeretail.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class UserServiceTests {

    private static final String JWT_SECRET = Base64.getEncoder()
        .encodeToString("user-service-jwt-secret-32-bytes!!".getBytes(StandardCharsets.UTF_8));

    private JdbcTemplate jdbc;
    private JwtService jwtService;
    private UserController controller;
    private SecurityConfig securityConfig;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        jwtService = new JwtService(JWT_SECRET);
        controller = new UserController(jdbc, jwtService, "admin@luxeretail.com");
        securityConfig = new SecurityConfig();
    }

    @Test
    void registerLoginBootstrapAdminAndJwtDecodeWork() {
        controller.ensureRoleColumn();

        Map<String, Object> adminReg = controller.register(Map.of(
            "name", "System Admin",
            "email", "admin@luxeretail.com",
            "password", "StrongPass123"
        ));
        assertEquals("ADMIN", adminReg.get("role"));
        assertEquals("REGISTERED", adminReg.get("status"));

        Map<String, Object> custReg = controller.register(Map.of(
            "name", "Jane Customer",
            "email", "jane@example.com",
            "password", "CustomerPass123"
        ));
        assertEquals("CUSTOMER", custReg.get("role"));

        assertThrows(ResponseStatusException.class, () -> controller.register(Map.of(
            "name", "A",
            "email", "bad-email",
            "password", "short"
        )));

        UUID uid = UUID.randomUUID();
        String hash = new BCryptPasswordEncoder().encode("StrongPass123");
        when(jdbc.queryForList(contains("FROM users WHERE email = ?"), eq("admin@luxeretail.com")))
            .thenReturn(List.of(Map.of(
                "user_id", uid,
                "name", "System Admin",
                "email", "admin@luxeretail.com",
                "password_hash", hash,
                "role", "CUSTOMER"
            )));

        Map<String, Object> loginRes = controller.login(Map.of(
            "email", "admin@luxeretail.com",
            "password", "StrongPass123"
        ));
        assertEquals("ADMIN", loginRes.get("role"));
        String token = loginRes.get("token").toString();

        JwtDecoder decoder = securityConfig.userJwtDecoder(JWT_SECRET);
        Jwt decoded = decoder.decode(token);
        assertEquals("ADMIN", decoded.getClaimAsString("role"));
        assertEquals(uid.toString(), decoded.getSubject());

        assertThrows(ResponseStatusException.class, () -> controller.login(Map.of(
            "email", "admin@luxeretail.com",
            "password", "WrongPass"
        )));
    }

    @Test
    void profileAndAdminUserManagementWork() {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        String oldHash = new BCryptPasswordEncoder().encode("OldPass123");

        Jwt adminJwt = new Jwt(
            "tok", Instant.now(), Instant.now().plusSeconds(3600),
            Map.of("alg", "HS256"),
            Map.of("sub", adminId.toString(), "role", "ADMIN")
        );

        when(jdbc.queryForList(contains("WHERE user_id = ?"), eq(adminId)))
            .thenReturn(List.of(Map.of(
                "userId", adminId.toString(),
                "name", "Admin",
                "email", "admin@luxeretail.com",
                "password_hash", oldHash,
                "role", "ADMIN",
                "createdAt", Instant.now().toString()
            )));

        assertEquals("admin@luxeretail.com", controller.currentUser(adminJwt).get("email"));

        Map<String, Object> updated = controller.updateProfile(adminJwt, Map.of(
            "name", "Updated Admin",
            "currentPassword", "OldPass123",
            "newPassword", "NewPass456!"
        ));
        assertEquals("Updated Admin", updated.get("name"));

        assertThrows(ResponseStatusException.class, () -> controller.updateProfile(adminJwt, Map.of(
            "name", "Updated Admin",
            "currentPassword", "WrongOld",
            "newPassword", "NewPass456!"
        )));

        assertThrows(ResponseStatusException.class, () ->
            controller.updateUserRole(adminId, Map.of("role", "CUSTOMER"), adminJwt)
        );

        when(jdbc.update(contains("UPDATE users SET role = ?"), eq("ADMIN"), eq(targetId))).thenReturn(1);
        assertEquals("ROLE_UPDATED", controller.updateUserRole(targetId, Map.of("role", "ADMIN"), adminJwt).get("status"));
    }
}

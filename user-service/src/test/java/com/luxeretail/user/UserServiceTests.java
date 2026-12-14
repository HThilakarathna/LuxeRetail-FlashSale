package com.luxeretail.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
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

    @Test
    void validationErrorsEdgeCasesAndJwtFailureBranchesCovered() throws Exception {
        doThrow(new DataAccessResourceFailureException("db")).when(jdbc).execute(anyString());
        assertDoesNotThrow(() -> controller.ensureRoleColumn());

        String shortSecret = Base64.getEncoder().encodeToString("short".getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () -> new JwtService(shortSecret));
        Jwt decodedDefault = securityConfig.userJwtDecoder(JWT_SECRET)
            .decode(jwtService.generateToken(UUID.randomUUID().toString(), "user@example.com"));
        assertEquals("CUSTOMER", decodedDefault.getClaimAsString("role"));

        JwtDecoder blankDecoder = securityConfig.userJwtDecoder("");
        assertThrows(BadJwtException.class, () -> blankDecoder.decode("any.token.here"));
        assertThrows(IllegalArgumentException.class, () -> securityConfig.userJwtDecoder(shortSecret));

        JwtDecoder decoder = securityConfig.userJwtDecoder(JWT_SECRET);
        String guestToken = signRawToken(UUID.randomUUID().toString(), "GUEST", "luxeretail", "luxeretail-api", 600);
        String badSubToken = signRawToken("not-a-uuid", "CUSTOMER", "luxeretail", "luxeretail-api", 600);
        String wrongAudToken = signRawToken(UUID.randomUUID().toString(), "CUSTOMER", "luxeretail", "wrong-aud", 600);
        assertThrows(JwtException.class, () -> decoder.decode(guestToken));
        assertThrows(JwtException.class, () -> decoder.decode(badSubToken));
        assertThrows(JwtException.class, () -> decoder.decode(wrongAudToken));

        Jwt guestJwt = new Jwt("t", Instant.now(), Instant.now().plusSeconds(60),
            Map.of("alg", "HS256"), Map.of("sub", UUID.randomUUID().toString(), "role", "GUEST"));
        assertTrue(
            securityConfig.userJwtAuthConverter().convert(guestJwt).getAuthorities()
                .stream()
                .noneMatch(a -> a.getAuthority().startsWith("ROLE_"))
        );
        Jwt adminRoleJwt = new Jwt("t", Instant.now(), Instant.now().plusSeconds(60),
            Map.of("alg", "HS256"), Map.of("sub", UUID.randomUUID().toString(), "role", "ADMIN"));
        assertTrue(
            securityConfig.userJwtAuthConverter().convert(adminRoleJwt).getAuthorities()
                .stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))
        );

        Map<String, String> shortPwReg = Map.of("name", "Valid User", "email", "valid@example.com", "password", "short");
        assertThrows(ResponseStatusException.class, () -> controller.register(shortPwReg));
        Map<String, String> longPwReg = Map.of("name", "Valid User", "email", "valid@example.com", "password", "a".repeat(73));
        assertThrows(ResponseStatusException.class, () -> controller.register(longPwReg));
        when(jdbc.update(contains("INSERT INTO users"), any(), any(), any(), any(), any()))
            .thenThrow(new DuplicateKeyException("dup"));
        Map<String, String> dupReg = Map.of("name", "Valid User", "email", "valid@example.com", "password", "StrongPass123");
        assertThrows(ResponseStatusException.class, () -> controller.register(dupReg));

        Map<String, String> blankLogin = Map.of("email", "", "password", "StrongPass123");
        assertThrows(ResponseStatusException.class, () -> controller.login(blankLogin));
        Map<String, String> missingLogin = Map.of("email", "missing@example.com", "password", "StrongPass123");
        assertThrows(ResponseStatusException.class, () -> controller.login(missingLogin));

        UUID regularId = UUID.randomUUID();
        String regularHash = new BCryptPasswordEncoder().encode("StrongPass123");
        Map<String, Object> regularRow = new HashMap<>();
        regularRow.put("user_id", regularId);
        regularRow.put("name", "Regular");
        regularRow.put("email", "regular@example.com");
        regularRow.put("password_hash", regularHash);
        regularRow.put("role", null);
        when(jdbc.queryForList(contains("FROM users WHERE email = ?"), eq("regular@example.com")))
            .thenReturn(List.of(regularRow));
        assertEquals("CUSTOMER", controller.login(Map.of(
            "email", "regular@example.com", "password", "StrongPass123"
        )).get("role"));

        Jwt missingJwt = new Jwt("t", Instant.now(), Instant.now().plusSeconds(60),
            Map.of("alg", "HS256"), Map.of("sub", UUID.randomUUID().toString(), "role", "CUSTOMER"));
        when(jdbc.queryForList(contains("WHERE user_id = ?"), any(UUID.class))).thenReturn(List.of());
        assertThrows(ResponseStatusException.class, () -> controller.currentUser(missingJwt));
        assertThrows(ResponseStatusException.class, () -> controller.updateProfile(missingJwt, Map.of("name", "Test")));

        when(jdbc.queryForList(contains("WHERE user_id = ?"), eq(regularId)))
            .thenReturn(List.of(Map.of(
                "name", "Regular", "email", "regular@example.com", "password_hash", regularHash, "role", "CUSTOMER"
            )));
        Jwt regularJwt = new Jwt("t", Instant.now(), Instant.now().plusSeconds(60),
            Map.of("alg", "HS256"), Map.of("sub", regularId.toString(), "role", "CUSTOMER"));
        assertThrows(ResponseStatusException.class, () -> controller.updateProfile(regularJwt, Map.of("name", "X")));
        assertEquals("Regular", controller.updateProfile(regularJwt, Map.of()).get("name"));

        when(jdbc.queryForList(contains("ORDER BY created_at DESC"))).thenReturn(List.of(Map.of("email", "regular@example.com")));
        assertEquals(1, controller.listAllUsers().size());

        Map<String, String> roleBad = Map.of("role", "SUPERUSER");
        assertThrows(ResponseStatusException.class, () -> controller.updateUserRole(regularId, roleBad, regularJwt));
        when(jdbc.update(contains("UPDATE users SET role = ?"), eq("CUSTOMER"), any(UUID.class))).thenReturn(0);
        UUID missingTargetId = UUID.randomUUID();
        Map<String, String> roleCust = Map.of("role", "CUSTOMER");
        assertThrows(ResponseStatusException.class, () -> controller.updateUserRole(missingTargetId, roleCust, regularJwt));
    }

    private String signRawToken(String sub, String role, String iss, String aud, long ttlSeconds) throws Exception {
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        long exp = Instant.now().getEpochSecond() + ttlSeconds;
        String header = enc.encodeToString("{\"alg\":\"HS256\"}".getBytes(StandardCharsets.UTF_8));
        String payload = enc.encodeToString((
            "{\"iss\":\"" + iss + "\",\"sub\":\"" + sub + "\",\"aud\":[\"" + aud + "\"]," +
            "\"role\":\"" + role + "\",\"exp\":" + exp + "}"
        ).getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(Base64.getDecoder().decode(JWT_SECRET), "HmacSHA256"));
        return header + "." + payload + "." + enc.encodeToString(mac.doFinal((header + "." + payload).getBytes(StandardCharsets.UTF_8)));
    }
}

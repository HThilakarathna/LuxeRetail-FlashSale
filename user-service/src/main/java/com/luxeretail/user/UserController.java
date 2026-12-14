package com.luxeretail.user;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private static final Logger log = LoggerFactory.getLogger(UserController.class);
    private static final Pattern EMAIL_PATTERN =
        Pattern.compile("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$");

    private final JdbcTemplate jdbcTemplate;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final JwtService jwtService;
    private final Set<String> bootstrapAdmins;

    public UserController(
            JdbcTemplate jdbcTemplate,
            JwtService jwtService,
            @Value("${ADMIN_BOOTSTRAP_EMAIL:}") String adminBootstrapEmails) {
        this.jdbcTemplate = jdbcTemplate;
        this.jwtService = jwtService;
        this.bootstrapAdmins = Arrays.stream(adminBootstrapEmails.split(","))
            .map(s -> s.trim().toLowerCase(Locale.ROOT))
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
    }

    @PostConstruct
    public void ensureRoleColumn() {
        try {
            jdbcTemplate.execute(
                "ALTER TABLE users ADD COLUMN IF NOT EXISTS role VARCHAR(20) NOT NULL DEFAULT 'CUSTOMER'"
            );
        } catch (DataAccessException ex) {
            log.warn("Role column migration skipped: {}", ex.getMessage());
        }
    }

    private boolean isBootstrapAdmin(String email) {
        return bootstrapAdmins.contains(email);
    }

    private void validatePassword(String password) {
        int byteLen = password.getBytes(StandardCharsets.UTF_8).length;
        if (password.length() < 8 || byteLen > 72) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Password must be between 8 and 72 characters"
            );
        }
    }

    @PostMapping("/register")
    public Map<String, Object> register(@RequestBody Map<String, String> request) {
        String name = request.getOrDefault("name", "").trim();
        String email = request.getOrDefault("email", "").trim().toLowerCase(Locale.ROOT);
        String password = request.getOrDefault("password", "");

        if (name.length() < 2 || name.length() > 150
                || email.isBlank() || email.length() > 255
                || !EMAIL_PATTERN.matcher(email).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid user details");
        }
        validatePassword(password);

        UUID userId = UUID.randomUUID();
        String passwordHash = encoder.encode(password);
        String role = isBootstrapAdmin(email) ? "ADMIN" : "CUSTOMER";

        try {
            jdbcTemplate.update(
                "INSERT INTO users (user_id, name, email, password_hash, role) VALUES (?, ?, ?, ?, ?)",
                userId, name, email, passwordHash, role
            );
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }

        return Map.of(
            "userId", userId.toString(),
            "name", name,
            "email", email,
            "role", role,
            "status", "REGISTERED"
        );
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Map<String, String> request) {
        String email = request.getOrDefault("email", "").trim().toLowerCase(Locale.ROOT);
        String password = request.getOrDefault("password", "");

        if (email.isBlank() || password.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }

        List<Map<String, Object>> users = jdbcTemplate.queryForList(
            "SELECT user_id, name, email, password_hash, role FROM users WHERE email = ?",
            email
        );

        if (users.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }

        Map<String, Object> user = users.get(0);
        if (!encoder.matches(password, (String) user.get("password_hash"))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }

        UUID userId = (UUID) user.get("user_id");
        String role = user.get("role") != null ? user.get("role").toString() : "CUSTOMER";
        if (isBootstrapAdmin(email) && !"ADMIN".equals(role)) {
            jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE user_id = ?", userId);
            role = "ADMIN";
        }

        String token = jwtService.generateToken(
            userId.toString(),
            user.get("email").toString(),
            role
        );

        return Map.of(
            "userId", userId.toString(),
            "name", user.get("name"),
            "email", user.get("email"),
            "role", role,
            "status", "LOGIN_SUCCESS",
            "token", token,
            "tokenType", "Bearer",
            "expiresIn", 3600
        );
    }

    @GetMapping("/me")
    public Map<String, Object> currentUser(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
            SELECT
                user_id::text AS "userId",
                name,
                email,
                role,
                created_at AS "createdAt"
            FROM users
            WHERE user_id = ?
            """, userId);

        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User profile not found");
        }
        return rows.get(0);
    }

    @PutMapping("/me")
    public Map<String, Object> updateProfile(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody Map<String, String> body) {
        UUID userId = UUID.fromString(jwt.getSubject());
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
            "SELECT name, email, password_hash, role, created_at FROM users WHERE user_id = ?",
            userId
        );
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User profile not found");
        }

        Map<String, Object> current = rows.get(0);
        String updatedName = body.containsKey("name")
            ? body.getOrDefault("name", "").trim()
            : current.get("name").toString();

        if (updatedName.length() < 2 || updatedName.length() > 150) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name must be 2 to 150 characters");
        }

        String newPassword = body.getOrDefault("newPassword", "");
        if (!newPassword.isEmpty()) {
            String currentPassword = body.getOrDefault("currentPassword", "");
            if (!encoder.matches(currentPassword, (String) current.get("password_hash"))) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Current password is incorrect");
            }
            validatePassword(newPassword);
            jdbcTemplate.update(
                "UPDATE users SET name = ?, password_hash = ? WHERE user_id = ?",
                updatedName, encoder.encode(newPassword), userId
            );
        } else {
            jdbcTemplate.update(
                "UPDATE users SET name = ? WHERE user_id = ?",
                updatedName, userId
            );
        }

        return Map.of(
            "userId", userId.toString(),
            "name", updatedName,
            "email", current.get("email"),
            "role", current.get("role"),
            "status", "PROFILE_UPDATED"
        );
    }

    @GetMapping("/admin/all")
    public List<Map<String, Object>> listAllUsers() {
        return jdbcTemplate.queryForList("""
            SELECT
                user_id::text AS "userId",
                name,
                email,
                role,
                created_at AS "createdAt"
            FROM users
            ORDER BY created_at DESC
            """);
    }

    @PatchMapping("/admin/{userId}/role")
    public Map<String, Object> updateUserRole(
            @PathVariable UUID userId,
            @RequestBody Map<String, String> body,
            @AuthenticationPrincipal Jwt jwt) {
        String targetRole = body.getOrDefault("role", "").trim().toUpperCase(Locale.ROOT);
        if (!"CUSTOMER".equals(targetRole) && !"ADMIN".equals(targetRole)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Role must be CUSTOMER or ADMIN");
        }
        if (UUID.fromString(jwt.getSubject()).equals(userId) && !"ADMIN".equals(targetRole)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot remove ADMIN role from your own account");
        }

        int updated = jdbcTemplate.update(
            "UPDATE users SET role = ? WHERE user_id = ?",
            targetRole, userId
        );
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }

        return Map.of(
            "userId", userId.toString(),
            "role", targetRole,
            "status", "ROLE_UPDATED"
        );
    }
}

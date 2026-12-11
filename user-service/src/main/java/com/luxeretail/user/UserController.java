package com.luxeretail.user;

import org.springframework.web.bind.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.Locale;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final JdbcTemplate jdbcTemplate;
    private final BCryptPasswordEncoder encoder =
        new BCryptPasswordEncoder();

    private final JwtService jwtService;

    public UserController(JdbcTemplate jdbcTemplate, JwtService jwtService) {
        this.jwtService = jwtService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostMapping("/register")
    public Map<String, Object> register(
            @RequestBody Map<String, String> request) {

        String name = request.getOrDefault("name", "");
        String email = request.getOrDefault("email", "")
            .trim().toLowerCase(Locale.ROOT);
        String password = request.getOrDefault("password", "");

        if (name.isBlank() || name.length() > 150 ||
            email.isBlank() || !email.contains("@") ||
            email.length() > 255 || password.length() < 8 ||
            password.getBytes(StandardCharsets.UTF_8).length > 72) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Invalid user details"
            );
        }

        UUID userId = UUID.randomUUID();

        String passwordHash = encoder.encode(password);

        try {
            jdbcTemplate.update(
                "INSERT INTO users " +
                "(user_id, name, email, password_hash) " +
                "VALUES (?, ?, ?, ?)",
                userId, name, email, passwordHash
            );
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT, "Email already registered"
            );
        }

        return Map.of(
            "userId", userId.toString(),
            "name", name,
            "email", email,
            "status", "REGISTERED"
        );
    }

    @PostMapping("/login")
    public Map<String, Object> login(
            @RequestBody Map<String, String> request) {

        String email = request.getOrDefault("email", "")
            .trim().toLowerCase(Locale.ROOT);
        String password = request.getOrDefault("password", "");

        List<Map<String, Object>> users =
            jdbcTemplate.queryForList(
                "SELECT user_id, name, email, password_hash " +
                "FROM users WHERE email = ?",
                email
            );

        if (users.isEmpty()) {
            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED, "Invalid credentials"
            );
        }

        Map<String, Object> user = users.get(0);

        if (!encoder.matches(
                password, (String) user.get("password_hash"))) {

            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED, "Invalid credentials"
            );
        }

        return Map.of(
            "userId", user.get("user_id").toString(),
            "name", user.get("name"),
            "email", user.get("email"),
            "status", "LOGIN_SUCCESS",
            "token", jwtService.generateToken(
                user.get("user_id").toString(),
                user.get("email").toString()
            ),
            "tokenType", "Bearer",
            "expiresIn", 3600
        );
    }
}


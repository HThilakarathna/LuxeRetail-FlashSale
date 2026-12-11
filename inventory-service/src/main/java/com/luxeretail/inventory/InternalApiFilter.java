package com.luxeretail.inventory;

import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Set;

@Component
public class InternalApiFilter extends OncePerRequestFilter {

    private final byte[] secret;

    private static final Set<String> ALLOWED_PATHS = Set.of(
        "/api/reservations/reserve",
        "/api/reservations/confirm",
        "/api/reservations/release"
    );

    public InternalApiFilter(
            @Value("${INTERNAL_API_KEY}") String key) {

        if (Base64.getDecoder().decode(key).length < 32) {
            throw new IllegalArgumentException(
                "Invalid internal API key"
            );
        }

        this.secret = key.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain)
            throws ServletException, IOException {

        String method = request.getMethod();
        String path = request.getRequestURI()
            .substring(request.getContextPath().length());

        if ("GET".equals(method) || "HEAD".equals(method)) {
            chain.doFilter(request, response);
            return;
        }

        if (!"POST".equals(method) ||
                !ALLOWED_PATHS.contains(path)) {
            response.setStatus(403);
            return;
        }

        String supplied = request.getHeader("X-Internal-Key");

        if (supplied == null ||
            !MessageDigest.isEqual(
                secret,
                supplied.getBytes(StandardCharsets.UTF_8))) {

            response.setStatus(403);
            return;
        }

        chain.doFilter(request, response);
    }
}

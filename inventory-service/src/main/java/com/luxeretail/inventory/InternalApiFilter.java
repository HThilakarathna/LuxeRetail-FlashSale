package com.luxeretail.inventory;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
public class InternalApiFilter extends OncePerRequestFilter {

    private final byte[] internalSecret;
    private final byte[] adminSigningKey;
    private final Set<String> permittedOrigins;

    private static final Set<String> RESERVATION_ENDPOINTS = Set.of(
        "/api/reservations/reserve",
        "/api/reservations/confirm",
        "/api/reservations/release"
    );

    public InternalApiFilter(
            @Value("${INTERNAL_API_KEY}") String internalKey,
            @Value("${JWT_SECRET:}") String jwtKey,
            @Value("${CORS_ALLOWED_ORIGINS:http://localhost:5173,http://127.0.0.1:5173}") String corsOrigins) {

        if (Base64.getDecoder().decode(internalKey).length < 32) {
            throw new IllegalArgumentException("Invalid internal API key");
        }
        this.internalSecret = internalKey.getBytes(StandardCharsets.UTF_8);

        if (jwtKey != null && !jwtKey.isBlank()) {
            byte[] keyBytes = Base64.getDecoder().decode(jwtKey);
            if (keyBytes.length < 32) {
                throw new IllegalArgumentException("Invalid JWT secret length");
            }
            this.adminSigningKey = keyBytes;
        } else {
            this.adminSigningKey = null;
        }

        this.permittedOrigins = Stream.of(corsOrigins.split(","))
            .map(String::trim)
            .filter(item -> !item.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {

        applyCorsIfAllowed(request, response);

        String method = request.getMethod();
        if ("OPTIONS".equalsIgnoreCase(method)) {
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        }

        String path = request.getRequestURI().substring(request.getContextPath().length());

        if (path.startsWith("/api/inventory/admin") || "PUT".equalsIgnoreCase(method) || "DELETE".equalsIgnoreCase(method)) {
            int status = checkAdminAuthorization(request.getHeader("Authorization"));
            if (status != HttpServletResponse.SC_OK) {
                response.setStatus(status);
                return;
            }
            chain.doFilter(request, response);
            return;
        }

        if ("GET".equals(method) || "HEAD".equals(method)) {
            chain.doFilter(request, response);
            return;
        }

        if (!"POST".equals(method) || !RESERVATION_ENDPOINTS.contains(path)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        String supplied = request.getHeader("X-Internal-Key");
        if (supplied == null || !MessageDigest.isEqual(internalSecret, supplied.getBytes(StandardCharsets.UTF_8))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        chain.doFilter(request, response);
    }

    private void applyCorsIfAllowed(HttpServletRequest req, HttpServletResponse res) {
        String reqOrigin = req.getHeader("Origin");
        if (reqOrigin != null && permittedOrigins.contains(reqOrigin)) {
            res.setHeader("Access-Control-Allow-Origin", reqOrigin);
            res.setHeader("Vary", "Origin");
            res.setHeader("Access-Control-Allow-Methods", "GET, PUT, DELETE, OPTIONS");
            res.setHeader("Access-Control-Allow-Headers", "Authorization, Content-Type, Accept");
        }
    }

    private int checkAdminAuthorization(String headerValue) {
        if (adminSigningKey == null || headerValue == null || !headerValue.startsWith("Bearer ")) {
            return HttpServletResponse.SC_UNAUTHORIZED;
        }

        String token = headerValue.substring(7).trim();
        int firstDot = token.indexOf('.');
        int secondDot = token.indexOf('.', firstDot + 1);
        if (firstDot <= 0 || secondDot <= firstDot + 1 || token.indexOf('.', secondDot + 1) != -1) {
            return HttpServletResponse.SC_UNAUTHORIZED;
        }

        try {
            String signedPart = token.substring(0, secondDot);
            byte[] signature = Base64.getUrlDecoder().decode(token.substring(secondDot + 1));

            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(adminSigningKey, "HmacSHA256"));
            if (!MessageDigest.isEqual(hmac.doFinal(signedPart.getBytes(StandardCharsets.UTF_8)), signature)) {
                return HttpServletResponse.SC_UNAUTHORIZED;
            }

            Map<String, Object> joseHeader = JsonParserFactory.getJsonParser().parseMap(
                new String(Base64.getUrlDecoder().decode(token.substring(0, firstDot)), StandardCharsets.UTF_8)
            );
            if (!"HS256".equals(joseHeader.get("alg"))) {
                return HttpServletResponse.SC_UNAUTHORIZED;
            }

            Map<String, Object> body = JsonParserFactory.getJsonParser().parseMap(
                new String(Base64.getUrlDecoder().decode(token.substring(firstDot + 1, secondDot)), StandardCharsets.UTF_8)
            );

            Object exp = body.get("exp");
            long now = Instant.now().getEpochSecond();
            if (!(exp instanceof Number expVal) || now >= expVal.longValue()) {
                return HttpServletResponse.SC_UNAUTHORIZED;
            }
            if (!"luxeretail".equals(body.get("iss"))) {
                return HttpServletResponse.SC_UNAUTHORIZED;
            }
            Object aud = body.get("aud");
            boolean audMatch = "luxeretail-api".equals(aud)
                || (aud instanceof Collection<?> c && c.contains("luxeretail-api"));
            if (!audMatch) {
                return HttpServletResponse.SC_UNAUTHORIZED;
            }

            return "ADMIN".equals(body.get("role"))
                ? HttpServletResponse.SC_OK
                : HttpServletResponse.SC_FORBIDDEN;
        } catch (GeneralSecurityException | RuntimeException ex) {
            return HttpServletResponse.SC_UNAUTHORIZED;
        }
    }
}

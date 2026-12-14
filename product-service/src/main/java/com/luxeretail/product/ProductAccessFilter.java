package com.luxeretail.product;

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
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class ProductAccessFilter extends OncePerRequestFilter {

    private final byte[] hmacKey;
    private final Set<String> allowedOrigins;

    public ProductAccessFilter(
            @Value("${JWT_SECRET:}") String jwtSecret,
            @Value("${CORS_ALLOWED_ORIGINS:http://localhost:5173,http://127.0.0.1:5173}") String origins) {
        if (jwtSecret != null && !jwtSecret.isBlank()) {
            byte[] decoded = Base64.getDecoder().decode(jwtSecret);
            if (decoded.length < 32) {
                throw new IllegalArgumentException("JWT secret must be at least 256 bits");
            }
            this.hmacKey = decoded;
        } else {
            this.hmacKey = new byte[0];
        }
        this.allowedOrigins = Arrays.stream(origins.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String origin = request.getHeader("Origin");
        if (origin != null && allowedOrigins.contains(origin)) {
            response.setHeader("Access-Control-Allow-Origin", origin);
            response.setHeader("Vary", "Origin");
            response.setHeader("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
            response.setHeader("Access-Control-Allow-Headers", "Authorization, Content-Type, Accept");
            response.setHeader("Access-Control-Max-Age", "3600");
        }

        String method = request.getMethod();
        if ("OPTIONS".equalsIgnoreCase(method)) {
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        }

        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)) {
            filterChain.doFilter(request, response);
            return;
        }

        int accessResult = evaluateAdminBearer(request.getHeader("Authorization"));
        if (accessResult != HttpServletResponse.SC_OK) {
            response.setStatus(accessResult);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private int evaluateAdminBearer(String authHeader) {
        if (hmacKey.length < 32 || authHeader == null || !authHeader.startsWith("Bearer ")) {
            return HttpServletResponse.SC_UNAUTHORIZED;
        }

        String[] segments = authHeader.substring(7).trim().split("\\.");
        if (segments.length != 3) {
            return HttpServletResponse.SC_UNAUTHORIZED;
        }

        try {
            String headerJson = new String(Base64.getUrlDecoder().decode(segments[0]), StandardCharsets.UTF_8);
            Map<String, Object> header = JsonParserFactory.getJsonParser().parseMap(headerJson);
            if (!"HS256".equals(header.get("alg"))) {
                return HttpServletResponse.SC_UNAUTHORIZED;
            }

            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacKey, "HmacSHA256"));
            byte[] expectedSig = mac.doFinal((segments[0] + "." + segments[1]).getBytes(StandardCharsets.UTF_8));
            byte[] providedSig = Base64.getUrlDecoder().decode(segments[2]);
            if (!MessageDigest.isEqual(expectedSig, providedSig)) {
                return HttpServletResponse.SC_UNAUTHORIZED;
            }

            String payloadJson = new String(Base64.getUrlDecoder().decode(segments[1]), StandardCharsets.UTF_8);
            Map<String, Object> claims = JsonParserFactory.getJsonParser().parseMap(payloadJson);

            long nowEpoch = Instant.now().getEpochSecond();
            Object expObj = claims.get("exp");
            if (!(expObj instanceof Number expNum) || nowEpoch >= expNum.longValue()) {
                return HttpServletResponse.SC_UNAUTHORIZED;
            }
            Object nbfObj = claims.get("nbf");
            if (nbfObj instanceof Number nbfNum && nowEpoch < nbfNum.longValue()) {
                return HttpServletResponse.SC_UNAUTHORIZED;
            }
            if (!"luxeretail".equals(claims.get("iss")) || !hasExpectedAudience(claims.get("aud"))) {
                return HttpServletResponse.SC_UNAUTHORIZED;
            }

            return "ADMIN".equals(claims.get("role"))
                ? HttpServletResponse.SC_OK
                : HttpServletResponse.SC_FORBIDDEN;
        } catch (GeneralSecurityException | RuntimeException ex) {
            return HttpServletResponse.SC_UNAUTHORIZED;
        }
    }

    private boolean hasExpectedAudience(Object audClaim) {
        if ("luxeretail-api".equals(audClaim)) {
            return true;
        }
        if (audClaim instanceof Collection<?> list) {
            return list.contains("luxeretail-api");
        }
        return false;
    }
}

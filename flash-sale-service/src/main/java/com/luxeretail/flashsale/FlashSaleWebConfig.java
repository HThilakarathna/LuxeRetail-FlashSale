package com.luxeretail.flashsale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Stream;

@Configuration
public class FlashSaleWebConfig implements WebMvcConfigurer {

    private final byte[] secretBytes;
    private final String[] corsOrigins;

    public FlashSaleWebConfig(
            @Value("${JWT_SECRET:}") String rawSecret,
            @Value("${CORS_ALLOWED_ORIGINS:http://localhost:5173,http://127.0.0.1:5173}") String allowedOrigins) {
        if (rawSecret != null && !rawSecret.isBlank()) {
            byte[] decoded = Base64.getDecoder().decode(rawSecret);
            if (decoded.length < 32) {
                throw new IllegalArgumentException("JWT_SECRET must decode to at least 32 bytes");
            }
            this.secretBytes = decoded;
        } else {
            this.secretBytes = null;
        }
        this.corsOrigins = Stream.of(allowedOrigins.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toArray(String[]::new);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
            .allowedOrigins(corsOrigins)
            .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
            .allowedHeaders("Authorization", "Content-Type", "Accept")
            .maxAge(3600);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new AdminMutationInterceptor()).addPathPatterns("/api/flash-sales/**");
    }

    private final class AdminMutationInterceptor implements HandlerInterceptor {

        @Override
        public boolean preHandle(
                HttpServletRequest request,
                HttpServletResponse response,
                Object handler) {

            String verb = request.getMethod();
            if ("GET".equalsIgnoreCase(verb)
                    || "HEAD".equalsIgnoreCase(verb)
                    || "OPTIONS".equalsIgnoreCase(verb)) {
                return true;
            }

            int code = verifyAdminToken(request.getHeader("Authorization"));
            if (code == HttpServletResponse.SC_OK) {
                return true;
            }
            response.setStatus(code);
            return false;
        }

        private int verifyAdminToken(String auth) {
            if (secretBytes == null || auth == null || !auth.startsWith("Bearer ")) {
                return HttpServletResponse.SC_UNAUTHORIZED;
            }

            String jwt = auth.substring(7).trim();
            String[] parts = jwt.split("\\.");
            if (parts.length != 3) {
                return HttpServletResponse.SC_UNAUTHORIZED;
            }

            try {
                Base64.Decoder urlDecoder = Base64.getUrlDecoder();
                Map<String, Object> headerMap = JsonParserFactory.getJsonParser().parseMap(
                    new String(urlDecoder.decode(parts[0]), StandardCharsets.UTF_8)
                );
                if (!"HS256".equals(headerMap.get("alg"))) {
                    return HttpServletResponse.SC_UNAUTHORIZED;
                }

                Mac sha256Hmac = Mac.getInstance("HmacSHA256");
                sha256Hmac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
                byte[] computed = sha256Hmac.doFinal((parts[0] + "." + parts[1]).getBytes(StandardCharsets.UTF_8));
                if (!MessageDigest.isEqual(computed, urlDecoder.decode(parts[2]))) {
                    return HttpServletResponse.SC_UNAUTHORIZED;
                }

                Map<String, Object> payloadMap = JsonParserFactory.getJsonParser().parseMap(
                    new String(urlDecoder.decode(parts[1]), StandardCharsets.UTF_8)
                );
                Object expClaim = payloadMap.get("exp");
                if (!(expClaim instanceof Number expNumber)
                        || Instant.now().getEpochSecond() >= expNumber.longValue()) {
                    return HttpServletResponse.SC_UNAUTHORIZED;
                }
                if (!"luxeretail".equals(payloadMap.get("iss"))) {
                    return HttpServletResponse.SC_UNAUTHORIZED;
                }
                Object audClaim = payloadMap.get("aud");
                boolean validAudience = "luxeretail-api".equals(audClaim)
                    || (audClaim instanceof Collection<?> values && values.contains("luxeretail-api"));
                if (!validAudience) {
                    return HttpServletResponse.SC_UNAUTHORIZED;
                }

                return "ADMIN".equals(payloadMap.get("role"))
                    ? HttpServletResponse.SC_OK
                    : HttpServletResponse.SC_FORBIDDEN;
            } catch (GeneralSecurityException | RuntimeException ex) {
                return HttpServletResponse.SC_UNAUTHORIZED;
            }
        }
    }
}

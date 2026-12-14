package com.luxeretail.order;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

@Configuration
public class SecurityConfig {

    @Bean
    public JwtDecoder jwtDecoder(@Value("${JWT_SECRET}") String secret) {
        byte[] key = Base64.getDecoder().decode(secret);
        if (key.length < 32) {
            throw new IllegalArgumentException("Invalid JWT secret");
        }

        SecretKeySpec secretKey = new SecretKeySpec(key, "HmacSHA256");
        NimbusJwtDecoder decoder = NimbusJwtDecoder
            .withSecretKey(secretKey)
            .macAlgorithm(MacAlgorithm.HS256)
            .build();

        OAuth2TokenValidator<Jwt> issuer =
            JwtValidators.createDefaultWithIssuer("luxeretail");

        OAuth2TokenValidator<Jwt> orderAudienceAndRole = jwt -> {
            String role = jwt.getClaimAsString("role");
            boolean allowedRole = "CUSTOMER".equals(role) || "ADMIN".equals(role);
            boolean valid = jwt.getAudience() != null
                && jwt.getAudience().contains("luxeretail-api")
                && jwt.getExpiresAt() != null
                && allowedRole;

            try {
                UUID.fromString(jwt.getSubject());
            } catch (RuntimeException ex) {
                valid = false;
            }

            return valid
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
        };

        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(issuer, orderAudienceAndRole));
        return decoder;
    }

    @Bean
    public JwtAuthenticationConverter orderJwtConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            String claimRole = jwt.getClaimAsString("role");
            return ("ADMIN".equals(claimRole) || "CUSTOMER".equals(claimRole))
                ? List.of(new SimpleGrantedAuthority("ROLE_" + claimRole))
                : List.of();
        });
        return converter;
    }

    @Bean
    public CorsConfigurationSource orderCorsSource(
            @Value("${CORS_ALLOWED_ORIGINS:http://localhost:5173,http://127.0.0.1:5173}") String allowed) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(
            Stream.of(allowed.split(",")).map(String::trim).filter(v -> !v.isEmpty()).toList()
        );
        cors.setAllowedMethods(List.of("GET", "POST", "PATCH", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        return source;
    }

    @Bean
    @SuppressWarnings("java:S4502")
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            @Qualifier("orderCorsSource") CorsConfigurationSource orderCorsSource) throws Exception {
        http
            .cors(cors -> cors.configurationSource(orderCorsSource))
            // Safe for stateless REST API: auth uses Authorization: Bearer JWT (no session/auth cookies).
            .csrf(csrf -> csrf.ignoringRequestMatchers("/api/orders/**"))
            .sessionManagement(session ->
                session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers("/actuator/health", "/error").permitAll()
                .requestMatchers("/api/orders/admin/**").hasAuthority("ROLE_ADMIN")
                .requestMatchers("/api/orders", "/api/orders/**").authenticated()
                .anyRequest().denyAll()
            )
            .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()));

        return http.build();
    }
}

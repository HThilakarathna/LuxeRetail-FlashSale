package com.luxeretail.user;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import javax.crypto.spec.SecretKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

@Service
public class JwtService {

    private final JwtEncoder encoder;

    public JwtService(@Value("${JWT_SECRET}") String secret) {
        byte[] key = Base64.getDecoder().decode(secret);
        if (key.length < 32) {
            throw new IllegalArgumentException("JWT secret must be at least 256 bits");
        }
        SecretKeySpec secretKey = new SecretKeySpec(key, "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(secretKey));
    }

    public String generateToken(String userId, String email) {
        return generateToken(userId, email, "CUSTOMER");
    }

    public String generateToken(String userId, String email, String role) {
        Instant now = Instant.now();
        String normalizedRole = "ADMIN".equalsIgnoreCase(role) ? "ADMIN" : "CUSTOMER";

        JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer("luxeretail")
            .subject(userId)
            .audience(List.of("luxeretail-api"))
            .issuedAt(now)
            .expiresAt(now.plusSeconds(3600))
            .claim("email", email)
            .claim("role", normalizedRole)
            .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}

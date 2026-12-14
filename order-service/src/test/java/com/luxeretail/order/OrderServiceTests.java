package com.luxeretail.order;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.client.circuitbreaker.CircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OrderServiceTests {

    private static final String SECRET = Base64.getEncoder()
        .encodeToString("order-secret-key-at-least-32-byte!".getBytes(StandardCharsets.UTF_8));

    private JdbcTemplate jdbc;
    private RestTemplate rest;
    private PricingService pricingService;
    private OrderController controller;

    @BeforeEach
    @SuppressWarnings({"rawtypes", "unchecked"})
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        rest = mock(RestTemplate.class);
        pricingService = new PricingService(rest);

        CircuitBreakerFactory cbFactory = mock(CircuitBreakerFactory.class);
        CircuitBreaker cb = new CircuitBreaker() {
            @Override
            public <T> T run(Supplier<T> toRun, Function<Throwable, T> fallback) {
                try {
                    return toRun.get();
                } catch (Throwable t) {
                    return fallback.apply(t);
                }
            }
        };
        when(cbFactory.create(anyString())).thenReturn(cb);

        controller = new OrderController(jdbc, rest, cbFactory, pricingService, SECRET);
    }

    @Test
    void pricingAndOrderCreationAndAdminEndpointsWork() {
        when(rest.getForObject(eq("http://product-service/api/products"), eq(Map[].class)))
            .thenReturn(new Map[]{Map.of("id", 1, "price", "4500.00")});
        when(rest.getForObject(eq("http://flash-sale-service/api/flash-sales"), eq(Map[].class)))
            .thenReturn(new Map[]{Map.of("productId", 1, "status", "ACTIVE", "discountPercentage", 20)});

        PricingService.PriceDetails details = pricingService.calculate(1, 2);
        assertEquals(new BigDecimal("3600.00"), details.unitPrice());
        assertEquals(new BigDecimal("7200.00"), details.totalAmount());

        when(rest.postForObject(contains("/reserve"), any(), eq(Boolean.class))).thenReturn(true);
        when(rest.postForObject(contains("/confirm"), any(), eq(Boolean.class))).thenReturn(true);
        when(jdbc.update(contains("SET status = 'CONFIRMED'"), any(UUID.class))).thenReturn(1);

        UUID userId = UUID.randomUUID();
        Jwt customerJwt = buildJwt(userId, "CUSTOMER");

        Map<String, Object> created = controller.createOrder(1, 2, customerJwt);
        assertEquals("CONFIRMED", created.get("status"));
        assertEquals(new BigDecimal("7200.00"), created.get("totalAmount"));

        assertThrows(ResponseStatusException.class, () -> controller.createOrder(1, 25, customerJwt));
        assertThrows(ResponseStatusException.class, () -> controller.createOrder(1, 0, customerJwt));

        UUID orderId = UUID.randomUUID();
        UUID otherUser = UUID.randomUUID();
        when(jdbc.queryForList(contains("WHERE order_id = ?"), eq(orderId)))
            .thenReturn(List.of(Map.of("orderId", orderId, "userId", otherUser, "status", "CONFIRMED")));

        assertThrows(ResponseStatusException.class, () -> controller.getOrderById(orderId, customerJwt));

        Jwt adminJwt = buildJwt(UUID.randomUUID(), "ADMIN");
        assertEquals("CONFIRMED", controller.getOrderById(orderId, adminJwt).get("status"));

        when(jdbc.update(contains("UPDATE orders SET status = ?"), eq("SHIPPED"), eq(orderId))).thenReturn(1);
        assertEquals("SHIPPED", controller.updateOrderStatus(orderId, Map.of("status", "SHIPPED")).get("status"));
        assertThrows(ResponseStatusException.class, () -> controller.updateOrderStatus(orderId, Map.of("status", "INVALID")));
    }

    @Test
    void securityConfigValidatesDecoderAndConverter() {
        SecurityConfig config = new SecurityConfig();
        JwtDecoder decoder = config.jwtDecoder(SECRET);
        assertNotNull(decoder);
        assertThrows(IllegalArgumentException.class, () -> config.jwtDecoder(
            Base64.getEncoder().encodeToString("short".getBytes(StandardCharsets.UTF_8))
        ));

        Jwt adminJwt = buildJwt(UUID.randomUUID(), "ADMIN");
        assertTrue(
            config.orderJwtConverter().convert(adminJwt).getAuthorities()
                .stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))
        );
    }

    private Jwt buildJwt(UUID userId, String role) {
        Instant now = Instant.now();
        return new Jwt(
            "token",
            now,
            now.plusSeconds(3600),
            Map.of("alg", "HS256"),
            Map.of(
                "iss", "luxeretail",
                "sub", userId.toString(),
                "aud", List.of("luxeretail-api"),
                "role", role
            )
        );
    }
}

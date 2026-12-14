package com.luxeretail.order;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.client.circuitbreaker.CircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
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
        String shortSecret = Base64.getEncoder().encodeToString("short".getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () -> config.jwtDecoder(shortSecret));

        Jwt adminJwt = buildJwt(UUID.randomUUID(), "ADMIN");
        assertTrue(
            config.orderJwtConverter().convert(adminJwt).getAuthorities()
                .stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))
        );
        Jwt customerJwt = buildJwt(UUID.randomUUID(), "CUSTOMER");
        assertTrue(
            config.orderJwtConverter().convert(customerJwt).getAuthorities()
                .stream()
                .anyMatch(a -> "ROLE_CUSTOMER".equals(a.getAuthority()))
        );
        Jwt unknownRoleJwt = buildJwt(UUID.randomUUID(), "GUEST");
        assertTrue(
            config.orderJwtConverter().convert(unknownRoleJwt).getAuthorities()
                .stream()
                .noneMatch(a -> a.getAuthority().startsWith("ROLE_"))
        );

        assertNotNull(new AppConfig().restTemplate());
    }

    @Test
    void pricingServiceEdgeCasesWork() {
        when(rest.getForObject(eq("http://product-service/api/products"), eq(Map[].class)))
            .thenReturn(null);
        assertThrows(ResponseStatusException.class, () -> pricingService.calculate(1, 1));

        when(rest.getForObject(eq("http://product-service/api/products"), eq(Map[].class)))
            .thenReturn(new Map[]{Map.of("id", 2, "price", "1000.00")});
        assertThrows(ResponseStatusException.class, () -> pricingService.calculate(1, 1));

        when(rest.getForObject(eq("http://product-service/api/products"), eq(Map[].class)))
            .thenReturn(new Map[]{Map.of("id", 1, "price", "1000.00")});
        when(rest.getForObject(eq("http://flash-sale-service/api/flash-sales"), eq(Map[].class)))
            .thenReturn(null);
        PricingService.PriceDetails noOffers = pricingService.calculate(1, 2);
        assertEquals(0, noOffers.discountPercentage());
        assertEquals(new BigDecimal("2000.00"), noOffers.totalAmount());

        when(rest.getForObject(eq("http://flash-sale-service/api/flash-sales"), eq(Map[].class)))
            .thenReturn(new Map[]{
                Map.of("productId", 2, "status", "ACTIVE", "discountPercentage", 50),
                Map.of("productId", 1, "status", "EXPIRED", "discountPercentage", 40),
                Map.of("productId", 1, "status", "ACTIVE", "discountPercentage", 10),
                Map.of("productId", 1, "status", "ACTIVE", "discountPercentage", 25)
            });
        PricingService.PriceDetails bestOffer = pricingService.calculate(1, 1);
        assertEquals(25, bestOffer.discountPercentage());
        assertEquals(new BigDecimal("750.00"), bestOffer.unitPrice());
    }

    @Test
    void orderListingRetrievalAndFailureRecoveryBranchesWork() {
        UUID userId = UUID.randomUUID();
        Jwt customerJwt = buildJwt(userId, "CUSTOMER");
        UUID orderId = UUID.randomUUID();

        when(jdbc.queryForList(contains("FROM orders WHERE user_id = ?"), eq(userId)))
            .thenReturn(List.of(Map.of("orderId", orderId, "status", "CONFIRMED")));
        assertEquals(1, controller.getOrders(customerJwt).size());

        when(jdbc.queryForList(contains("FROM orders\n")))
            .thenReturn(List.of(Map.of("orderId", orderId)));
        assertEquals(1, controller.listAllOrders().size());

        when(jdbc.queryForList(contains("WHERE order_id = ?"), eq(orderId)))
            .thenReturn(List.of());
        assertThrows(ResponseStatusException.class, () -> controller.getOrderById(orderId, customerJwt));

        when(jdbc.queryForList(contains("WHERE order_id = ?"), eq(orderId)))
            .thenReturn(List.of(Map.of("orderId", orderId, "userId", userId, "status", "PENDING")));
        assertEquals("PENDING", controller.getOrderById(orderId, customerJwt).get("status"));

        when(jdbc.update(contains("UPDATE orders SET status = ?"), eq("DELIVERED"), eq(orderId)))
            .thenReturn(0);
        assertThrows(ResponseStatusException.class, () -> controller.updateOrderStatus(orderId, Map.of("status", "DELIVERED")));

        assertThrows(ResponseStatusException.class, () -> controller.createOrder(0, 1, customerJwt));

        when(rest.getForObject(eq("http://product-service/api/products"), eq(Map[].class)))
            .thenThrow(new RestClientException("down"));
        assertThrows(ResponseStatusException.class, () -> controller.createOrder(1, 1, customerJwt));

        when(rest.getForObject(eq("http://product-service/api/products"), eq(Map[].class)))
            .thenReturn(new Map[]{Map.of("id", 1, "price", "1000.00")});
        when(rest.getForObject(eq("http://flash-sale-service/api/flash-sales"), eq(Map[].class)))
            .thenReturn(new Map[]{});

        when(rest.postForObject(contains("/reserve"), any(), eq(Boolean.class)))
            .thenThrow(HttpClientErrorException.create(HttpStatus.CONFLICT, "Conflict", null, null, null));
        when(jdbc.update(contains("SET status = 'CANCELLED'"), any(UUID.class))).thenReturn(1);
        ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
            () -> controller.createOrder(1, 1, customerJwt));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());

        reset(rest);
        when(rest.getForObject(eq("http://product-service/api/products"), eq(Map[].class)))
            .thenReturn(new Map[]{Map.of("id", 1, "price", "1000.00")});
        when(rest.getForObject(eq("http://flash-sale-service/api/flash-sales"), eq(Map[].class)))
            .thenReturn(new Map[]{});
        when(rest.postForObject(contains("/reserve"), any(), eq(Boolean.class)))
            .thenThrow(HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "Bad", null, null, null));
        assertThrows(ResponseStatusException.class, () -> controller.createOrder(1, 1, customerJwt));

        reset(rest);
        when(rest.getForObject(eq("http://product-service/api/products"), eq(Map[].class)))
            .thenReturn(new Map[]{Map.of("id", 1, "price", "1000.00")});
        when(rest.getForObject(eq("http://flash-sale-service/api/flash-sales"), eq(Map[].class)))
            .thenReturn(new Map[]{});
        when(rest.postForObject(contains("/reserve"), any(), eq(Boolean.class))).thenReturn(null);
        assertThrows(ResponseStatusException.class, () -> controller.createOrder(1, 1, customerJwt));

        when(rest.postForObject(contains("/reserve"), any(), eq(Boolean.class))).thenReturn(true);
        when(jdbc.update(contains("SET status = 'CONFIRMED'"), any(UUID.class))).thenReturn(0);
        when(jdbc.update(contains("SET status = 'CANCELLED'"), any(UUID.class))).thenReturn(1);
        when(rest.postForObject(contains("/release"), any(), eq(Boolean.class))).thenReturn(false);
        assertThrows(ResponseStatusException.class, () -> controller.createOrder(1, 1, customerJwt));

        when(rest.postForObject(contains("/release"), any(), eq(Boolean.class)))
            .thenThrow(new RestClientException("release failed"));
        assertThrows(ResponseStatusException.class, () -> controller.createOrder(1, 1, customerJwt));

        when(jdbc.update(contains("SET status = 'CANCELLED'"), any(UUID.class)))
            .thenThrow(new DataAccessResourceFailureException("db down"));
        assertThrows(ResponseStatusException.class, () -> controller.createOrder(1, 1, customerJwt));

        when(jdbc.update(contains("SET status = 'CONFIRMED'"), any(UUID.class))).thenReturn(1);
        when(rest.postForObject(contains("/confirm"), any(), eq(Boolean.class))).thenReturn(false);
        assertEquals("CONFIRMED", controller.createOrder(1, 1, customerJwt).get("status"));

        when(rest.postForObject(contains("/confirm"), any(), eq(Boolean.class)))
            .thenThrow(new RestClientException("confirm timeout"));
        assertEquals("CONFIRMED", controller.createOrder(1, 1, customerJwt).get("status"));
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

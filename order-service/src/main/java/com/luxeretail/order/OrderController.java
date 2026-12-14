package com.luxeretail.order;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);
    private static final int MAX_ORDER_QUANTITY = 20;
    private static final Set<String> ALLOWED_ORDER_STATUSES = Set.of(
        "PENDING", "CONFIRMED", "PROCESSING", "SHIPPED", "DELIVERED", "CANCELLED"
    );

    private final JdbcTemplate jdbcTemplate;
    private final RestTemplate restTemplate;
    private final CircuitBreakerFactory<?, ?> circuitBreakerFactory;
    private final PricingService pricingService;
    private final String internalApiKey;

    public OrderController(
            JdbcTemplate jdbcTemplate,
            RestTemplate restTemplate,
            CircuitBreakerFactory<?, ?> circuitBreakerFactory,
            PricingService pricingService,
            @Value("${INTERNAL_API_KEY}") String internalApiKey) {
        this.jdbcTemplate = jdbcTemplate;
        this.restTemplate = restTemplate;
        this.circuitBreakerFactory = circuitBreakerFactory;
        this.pricingService = pricingService;
        this.internalApiKey = internalApiKey;
    }

    private HttpEntity<Void> internalRequest() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Internal-Key", internalApiKey);
        return new HttpEntity<>(headers);
    }

    @GetMapping
    public List<Map<String, Object>> getOrders(@AuthenticationPrincipal Jwt jwt) {
        return jdbcTemplate.queryForList("""
            SELECT
                order_id AS "orderId",
                product_id AS "productId",
                quantity,
                status,
                original_price AS "originalPrice",
                discount_percentage AS "discountPercentage",
                unit_price AS "unitPrice",
                total_amount AS "totalAmount",
                created_at AS "createdAt"
            FROM orders WHERE user_id = ?
            ORDER BY created_at DESC
            """, UUID.fromString(jwt.getSubject()));
    }

    @GetMapping("/{orderId}")
    public Map<String, Object> getOrderById(
            @PathVariable UUID orderId,
            @AuthenticationPrincipal Jwt jwt) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
            SELECT
                order_id AS "orderId",
                user_id AS "userId",
                product_id AS "productId",
                quantity,
                status,
                original_price AS "originalPrice",
                discount_percentage AS "discountPercentage",
                unit_price AS "unitPrice",
                total_amount AS "totalAmount",
                created_at AS "createdAt"
            FROM orders
            WHERE order_id = ?
            """, orderId);

        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }

        Map<String, Object> order = rows.get(0);
        UUID ownerId = (UUID) order.get("userId");
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        if (!isAdmin && (ownerId == null || !ownerId.equals(UUID.fromString(jwt.getSubject())))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied to order");
        }

        return order;
    }

    @PostMapping
    public Map<String, Object> createOrder(
            @RequestParam int productId,
            @RequestParam int quantity,
            @AuthenticationPrincipal Jwt jwt) {

        if (productId <= 0 || quantity <= 0 || quantity > MAX_ORDER_QUANTITY) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Order quantity must be between 1 and " + MAX_ORDER_QUANTITY
            );
        }

        PricingService.PriceDetails price;
        try {
            price = pricingService.calculate(productId, quantity);
        } catch (RestClientException ex) {
            throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Pricing service unavailable"
            );
        }

        UUID userId = UUID.fromString(jwt.getSubject());
        UUID orderId = UUID.randomUUID();

        jdbcTemplate.update("""
            INSERT INTO orders
            (user_id, order_id, product_id, quantity, status,
             original_price, discount_percentage,
             unit_price, total_amount)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            userId, orderId, productId, quantity, "PENDING",
            price.originalPrice(),
            price.discountPercentage(),
            price.unitPrice(),
            price.totalAmount()
        );

        String base = "http://inventory-service/api/reservations";
        String reserveUrl = base + "/reserve"
            + "?reservationId=" + orderId
            + "&productId=" + productId
            + "&quantity=" + quantity;

        Boolean reserved = circuitBreakerFactory
            .create("inventoryService")
            .run(() -> {
                try {
                    return restTemplate.postForObject(
                        reserveUrl, internalRequest(), Boolean.class
                    );
                } catch (HttpClientErrorException ex) {
                    if (ex.getStatusCode() == HttpStatus.CONFLICT) {
                        return false;
                    }
                    throw ex;
                }
            }, error -> {
                log.error("Reservation outcome uncertain: {}", orderId);
                throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Reservation requires reconciliation"
                );
            });

        if (reserved == null) {
            throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Reservation outcome uncertain"
            );
        }

        if (!reserved) {
            cancelPending(orderId);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient stock");
        }

        try {
            int updated = jdbcTemplate.update("""
                UPDATE orders
                SET status = 'CONFIRMED'
                WHERE order_id = ? AND status = 'PENDING'
                """, orderId);

            if (updated != 1) {
                throw new IllegalStateException("Order confirmation failed");
            }
        } catch (RuntimeException ex) {
            if (cancelPending(orderId)) {
                try {
                    Boolean released = restTemplate.postForObject(
                        base + "/release?reservationId=" + orderId,
                        internalRequest(), Boolean.class
                    );
                    if (!Boolean.TRUE.equals(released)) {
                        log.error("Stock release pending: {}", orderId);
                    }
                } catch (RestClientException releaseError) {
                    log.error("Stock recovery requires retry: {}", orderId);
                }
            }

            throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Order confirmation failed"
            );
        }

        try {
            Boolean confirmed = restTemplate.postForObject(
                base + "/confirm?reservationId=" + orderId,
                internalRequest(), Boolean.class
            );
            if (!Boolean.TRUE.equals(confirmed)) {
                log.error("Reservation confirmation pending: {}", orderId);
            }
        } catch (RestClientException ex) {
            log.error("Reservation confirmation requires retry: {}", orderId);
        }

        return Map.of(
            "orderId", orderId.toString(),
            "productId", productId,
            "quantity", quantity,
            "status", "CONFIRMED",
            "originalPrice", price.originalPrice(),
            "discountPercentage", price.discountPercentage(),
            "unitPrice", price.unitPrice(),
            "totalAmount", price.totalAmount()
        );
    }

    @GetMapping("/admin/all")
    public List<Map<String, Object>> listAllOrders() {
        return jdbcTemplate.queryForList("""
            SELECT
                order_id AS "orderId",
                user_id AS "userId",
                product_id AS "productId",
                quantity,
                status,
                original_price AS "originalPrice",
                discount_percentage AS "discountPercentage",
                unit_price AS "unitPrice",
                total_amount AS "totalAmount",
                created_at AS "createdAt"
            FROM orders
            ORDER BY created_at DESC
            """);
    }

    @PatchMapping("/admin/{orderId}/status")
    public Map<String, Object> updateOrderStatus(
            @PathVariable UUID orderId,
            @RequestBody Map<String, String> body) {
        String newStatus = body.getOrDefault("status", "").trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_ORDER_STATUSES.contains(newStatus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order status");
        }

        int updated = jdbcTemplate.update(
            "UPDATE orders SET status = ? WHERE order_id = ?",
            newStatus, orderId
        );
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }

        return Map.of(
            "orderId", orderId.toString(),
            "status", newStatus
        );
    }

    private boolean cancelPending(UUID orderId) {
        try {
            return jdbcTemplate.update("""
                UPDATE orders
                SET status = 'CANCELLED'
                WHERE order_id = ? AND status = 'PENDING'
                """, orderId) == 1;
        } catch (DataAccessException ex) {
            log.error("Order reconciliation required: {}", orderId);
            return false;
        }
    }
}

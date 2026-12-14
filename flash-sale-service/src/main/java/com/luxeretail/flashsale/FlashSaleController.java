package com.luxeretail.flashsale;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/flash-sales")
public class FlashSaleController {

    private final JdbcTemplate jdbcTemplate;

    public FlashSaleController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping
    public List<Map<String, Object>> getFlashSales() {
        return jdbcTemplate.queryForList("""
            SELECT
                f.sale_id AS "saleId",
                f.sale_name AS "saleName",
                o.product_id AS "productId",
                o.original_price AS "originalPrice",
                o.discount_percentage AS "discountPercentage",
                o.sale_price AS "salePrice",
                f.start_time AS "startTime",
                f.end_time AS "endTime",
                GREATEST(
                    0,
                    FLOOR(EXTRACT(EPOCH FROM
                    (f.end_time - CURRENT_TIMESTAMP)))
                )::BIGINT AS "remainingSeconds",
                CASE
                    WHEN CURRENT_TIMESTAMP < f.start_time
                        THEN 'UPCOMING'
                    WHEN CURRENT_TIMESTAMP >= f.end_time
                        THEN 'EXPIRED'
                    ELSE 'ACTIVE'
                END AS status
            FROM flash_sales f
            JOIN sale_offers o
                ON f.sale_id = o.sale_id
            ORDER BY f.sale_id, o.product_id
            """);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> createFlashSaleOffer(@RequestBody Map<String, Object> body) {
        String saleName = String.valueOf(body.getOrDefault("saleName", "LuxeRetail Global Flash Sale")).trim();
        if (saleName.length() < 2 || saleName.length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sale name must be 2 to 200 characters");
        }

        int productId = parsePositiveInt(body.get("productId"), "Invalid product ID");
        int discount = parsePositiveInt(body.get("discountPercentage"), "Invalid discount percentage");
        if (discount < 1 || discount > 90) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Discount percentage must be between 1 and 90");
        }

        BigDecimal originalPrice = parsePrice(body.get("originalPrice"));
        BigDecimal salePrice = calculateDiscountedPrice(originalPrice, discount);

        Instant startInstant = parseInstantOrDefault(body.get("startTime"), Instant.now());
        int durationHours = body.get("durationHours") != null
            ? parsePositiveInt(body.get("durationHours"), "Invalid duration hours")
            : 24;
        if (durationHours > 720) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Duration cannot exceed 720 hours");
        }
        Instant endInstant = parseInstantOrDefault(
            body.get("endTime"),
            startInstant.plus(durationHours, ChronoUnit.HOURS)
        );
        if (!endInstant.isAfter(startInstant)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "End time must be after start time");
        }

        int saleId;
        if (body.get("saleId") != null && !body.get("saleId").toString().isBlank()) {
            saleId = parsePositiveInt(body.get("saleId"), "Invalid sale ID");
            int updatedCampaign = jdbcTemplate.update(
                "UPDATE flash_sales SET sale_name = ?, start_time = ?, end_time = ? WHERE sale_id = ?",
                saleName, Timestamp.from(startInstant), Timestamp.from(endInstant), saleId
            );
            if (updatedCampaign == 0) {
                jdbcTemplate.update(
                    "INSERT INTO flash_sales (sale_id, sale_name, start_time, end_time) VALUES (?, ?, ?, ?)",
                    saleId, saleName, Timestamp.from(startInstant), Timestamp.from(endInstant)
                );
            }
        } else {
            Integer nextSaleId = jdbcTemplate.queryForObject(
                "SELECT COALESCE(MAX(sale_id), 0) + 1 FROM flash_sales",
                Integer.class
            );
            saleId = nextSaleId != null ? nextSaleId : 1;
            jdbcTemplate.update(
                "INSERT INTO flash_sales (sale_id, sale_name, start_time, end_time) VALUES (?, ?, ?, ?)",
                saleId, saleName, Timestamp.from(startInstant), Timestamp.from(endInstant)
            );
        }

        jdbcTemplate.update("""
            INSERT INTO sale_offers
                (sale_id, product_id, discount_percentage, original_price, sale_price)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT (sale_id, product_id) DO UPDATE SET
                discount_percentage = EXCLUDED.discount_percentage,
                original_price = EXCLUDED.original_price,
                sale_price = EXCLUDED.sale_price
            """,
            saleId, productId, discount, originalPrice, salePrice
        );

        return Map.of(
            "saleId", saleId,
            "saleName", saleName,
            "productId", productId,
            "originalPrice", originalPrice,
            "discountPercentage", discount,
            "salePrice", salePrice,
            "startTime", startInstant.toString(),
            "endTime", endInstant.toString()
        );
    }

    @PutMapping("/{saleId}/offers/{productId}")
    @Transactional
    public Map<String, Object> updateFlashSaleOffer(
            @PathVariable int saleId,
            @PathVariable int productId,
            @RequestBody Map<String, Object> body) {

        List<Map<String, Object>> existing = jdbcTemplate.queryForList("""
            SELECT f.sale_name, f.start_time, f.end_time, o.original_price, o.discount_percentage
            FROM flash_sales f
            JOIN sale_offers o ON f.sale_id = o.sale_id
            WHERE o.sale_id = ? AND o.product_id = ?
            """, saleId, productId);

        if (existing.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Flash sale offer not found");
        }

        Map<String, Object> row = existing.get(0);
        int discount = body.get("discountPercentage") != null
            ? parsePositiveInt(body.get("discountPercentage"), "Invalid discount percentage")
            : ((Number) row.get("discount_percentage")).intValue();

        if (discount < 1 || discount > 90) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Discount percentage must be between 1 and 90");
        }

        BigDecimal originalPrice = body.get("originalPrice") != null
            ? parsePrice(body.get("originalPrice"))
            : new BigDecimal(row.get("original_price").toString());

        BigDecimal salePrice = calculateDiscountedPrice(originalPrice, discount);

        if (body.get("saleName") != null || body.get("endTime") != null) {
            String saleName = body.get("saleName") != null
                ? body.get("saleName").toString().trim()
                : row.get("sale_name").toString();
            if (saleName.length() < 2 || saleName.length() > 200) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sale name must be 2 to 200 characters");
            }

            Instant currentStart = ((Timestamp) row.get("start_time")).toInstant();
            Instant currentEnd = ((Timestamp) row.get("end_time")).toInstant();
            Instant newEnd = parseInstantOrDefault(body.get("endTime"), currentEnd);
            if (!newEnd.isAfter(currentStart)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "End time must be after start time");
            }

            jdbcTemplate.update(
                "UPDATE flash_sales SET sale_name = ?, end_time = ? WHERE sale_id = ?",
                saleName, Timestamp.from(newEnd), saleId
            );
        }

        jdbcTemplate.update("""
            UPDATE sale_offers
            SET discount_percentage = ?, original_price = ?, sale_price = ?
            WHERE sale_id = ? AND product_id = ?
            """, discount, originalPrice, salePrice, saleId, productId);

        return Map.of(
            "saleId", saleId,
            "productId", productId,
            "originalPrice", originalPrice,
            "discountPercentage", discount,
            "salePrice", salePrice,
            "status", "UPDATED"
        );
    }

    @DeleteMapping("/{saleId}/offers/{productId}")
    @Transactional
    public Map<String, Object> deleteFlashSaleOffer(
            @PathVariable int saleId,
            @PathVariable int productId) {
        int deleted = jdbcTemplate.update(
            "DELETE FROM sale_offers WHERE sale_id = ? AND product_id = ?",
            saleId, productId
        );
        if (deleted == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Flash sale offer not found");
        }

        Integer remaining = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sale_offers WHERE sale_id = ?",
            Integer.class,
            saleId
        );
        if (remaining != null && remaining == 0) {
            jdbcTemplate.update("DELETE FROM flash_sales WHERE sale_id = ?", saleId);
        }

        return Map.of(
            "saleId", saleId,
            "productId", productId,
            "status", "DELETED"
        );
    }

    private int parsePositiveInt(Object raw, String message) {
        if (raw == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        try {
            int val = Integer.parseInt(raw.toString().trim());
            if (val <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
            }
            return val;
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private BigDecimal parsePrice(Object raw) {
        if (raw == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Original price is required");
        }
        try {
            BigDecimal val = new BigDecimal(raw.toString().trim()).setScale(2, RoundingMode.HALF_UP);
            if (val.compareTo(BigDecimal.ZERO) <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Original price must be positive");
            }
            return val;
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid original price");
        }
    }

    private BigDecimal calculateDiscountedPrice(BigDecimal original, int discountPct) {
        return original
            .multiply(BigDecimal.valueOf(100L - discountPct))
            .divide(BigDecimal.valueOf(100L), 2, RoundingMode.HALF_UP);
    }

    private Instant parseInstantOrDefault(Object raw, Instant fallback) {
        if (raw == null || raw.toString().isBlank()) {
            return fallback;
        }
        try {
            return Instant.parse(raw.toString().trim());
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid ISO-8601 timestamp");
        }
    }
}

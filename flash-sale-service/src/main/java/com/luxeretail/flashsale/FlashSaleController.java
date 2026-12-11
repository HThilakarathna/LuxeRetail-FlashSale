package com.luxeretail.flashsale;

import org.springframework.web.bind.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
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
}

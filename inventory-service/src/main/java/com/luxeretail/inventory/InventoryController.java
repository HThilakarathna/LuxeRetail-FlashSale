package com.luxeretail.inventory;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    private static final int MAX_STOCK_LIMIT = 100_000;
    private final JdbcTemplate jdbcTemplate;

    public InventoryController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping
    public Map<Integer, Integer> getInventory() {
        Map<Integer, Integer> inventory = new LinkedHashMap<>();
        jdbcTemplate.query(
            "SELECT product_id, available_stock FROM inventory ORDER BY product_id",
            rs -> {
                inventory.put(
                    rs.getInt("product_id"),
                    rs.getInt("available_stock")
                );
            }
        );
        return inventory;
    }

    @GetMapping("/{productId}")
    public Map<String, Object> getStock(@PathVariable int productId) {
        List<Integer> rows = jdbcTemplate.query(
            "SELECT available_stock FROM inventory WHERE product_id = ?",
            (rs, rowNum) -> rs.getInt("available_stock"),
            productId
        );

        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
        }

        return Map.of(
            "productId", productId,
            "availableStock", rows.get(0)
        );
    }

    @PutMapping("/{productId}")
    public Map<String, Object> upsertStock(
            @PathVariable int productId,
            @RequestBody Map<String, Object> payload) {
        if (productId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid product ID");
        }

        int stock;
        try {
            Object raw = payload.get("availableStock");
            if (raw == null) {
                throw new NumberFormatException("Missing stock");
            }
            stock = Integer.parseInt(raw.toString().trim());
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid stock quantity");
        }

        if (stock < 0 || stock > MAX_STOCK_LIMIT) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Stock must be between 0 and " + MAX_STOCK_LIMIT
            );
        }

        jdbcTemplate.update("""
            INSERT INTO inventory (product_id, available_stock)
            VALUES (?, ?)
            ON CONFLICT (product_id)
            DO UPDATE SET available_stock = EXCLUDED.available_stock
            """, productId, stock);

        return Map.of(
            "productId", productId,
            "availableStock", stock,
            "status", "UPDATED"
        );
    }

    @GetMapping("/admin/details")
    public Map<String, Object> getAdminInventoryDetails() {
        List<Map<String, Object>> items = jdbcTemplate.queryForList("""
            SELECT
                i.product_id AS "productId",
                i.available_stock AS "availableStock",
                COALESCE(SUM(CASE WHEN r.status = 'RESERVED' THEN r.quantity ELSE 0 END), 0)::INT AS "reservedUnits",
                COALESCE(SUM(CASE WHEN r.status = 'CONFIRMED' THEN r.quantity ELSE 0 END), 0)::INT AS "confirmedUnits"
            FROM inventory i
            LEFT JOIN stock_reservations r ON i.product_id = r.product_id
            GROUP BY i.product_id, i.available_stock
            ORDER BY i.product_id
            """);

        List<Map<String, Object>> recentReservations = jdbcTemplate.queryForList("""
            SELECT
                reservation_id::text AS "reservationId",
                product_id AS "productId",
                quantity,
                status,
                updated_at AS "updatedAt"
            FROM stock_reservations
            ORDER BY updated_at DESC
            LIMIT 25
            """);

        return Map.of(
            "items", items,
            "recentReservations", recentReservations
        );
    }

    @DeleteMapping("/admin/{productId}")
    public Map<String, Object> deleteInventoryRecord(@PathVariable int productId) {
        try {
            int deleted = jdbcTemplate.update(
                "DELETE FROM inventory WHERE product_id = ?",
                productId
            );
            if (deleted == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Inventory record not found");
            }
            return Map.of("productId", productId, "status", "DELETED");
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Cannot delete inventory with existing reservation history"
            );
        }
    }
}

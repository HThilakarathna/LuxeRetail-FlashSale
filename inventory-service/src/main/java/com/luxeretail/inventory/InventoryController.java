package com.luxeretail.inventory;

import org.springframework.web.bind.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import java.util.LinkedHashMap;

@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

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
    public Map<String, Object> getStock(
            @PathVariable int productId) {

        Integer stock = getInventory().get(productId);

        if (stock == null) {
            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND, "Product not found"
            );
        }

        return Map.of(
            "productId", productId,
            "availableStock", stock
        );
    }

    @PostMapping("/reserve")
    public boolean reserveStock(
            @RequestParam int productId,
            @RequestParam int quantity) {

        if (quantity <= 0) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Invalid quantity"
            );
        }

        int updated = jdbcTemplate.update(
            "UPDATE inventory SET available_stock = available_stock - ? " +
            "WHERE product_id = ? AND available_stock >= ?",
            quantity, productId, quantity
        );

        if (updated == 0) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT, "Insufficient stock or unknown product"
            );
        }

        return true;
    }
}

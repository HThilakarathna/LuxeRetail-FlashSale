package com.luxeretail.product;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

@RestController
public class ProductController {

    private static final Logger log = LoggerFactory.getLogger(ProductController.class);
    private static final BigDecimal MAX_PRICE = new BigDecimal("9999999.99");

    private final JdbcTemplate jdbcTemplate;

    public ProductController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostConstruct
    public void migrateProductColumns() {
        try {
            jdbcTemplate.execute(
                "ALTER TABLE products ADD COLUMN IF NOT EXISTS category VARCHAR(80) NOT NULL DEFAULT 'Audio'"
            );
            jdbcTemplate.execute(
                "ALTER TABLE products ADD COLUMN IF NOT EXISTS description TEXT NOT NULL DEFAULT ''"
            );
            jdbcTemplate.execute(
                "ALTER TABLE products ADD COLUMN IF NOT EXISTS image_url TEXT NOT NULL DEFAULT ''"
            );
        } catch (DataAccessException ex) {
            log.warn("Product column check skipped: {}", ex.getMessage());
        }
    }

    @GetMapping("/api/products")
    public List<Map<String, Object>> getProducts() {
        return jdbcTemplate.queryForList("""
            SELECT
                id,
                name,
                price,
                category,
                description,
                image_url AS "imageUrl"
            FROM products
            ORDER BY id
            """);
    }

    @GetMapping("/api/products/{id}")
    public Map<String, Object> getProductById(@PathVariable int id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
            SELECT
                id,
                name,
                price,
                category,
                description,
                image_url AS "imageUrl"
            FROM products
            WHERE id = ?
            """, id);

        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
        }
        return rows.get(0);
    }

    @PostMapping("/api/products")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> createProduct(@RequestBody Map<String, Object> payload) {
        ValidatedProduct product = validatePayload(payload);

        Integer nextId = jdbcTemplate.queryForObject(
            "SELECT COALESCE(MAX(id), 0) + 1 FROM products",
            Integer.class
        );
        int id = nextId != null ? nextId : 1;

        jdbcTemplate.update("""
            INSERT INTO products (id, name, price, category, description, image_url)
            VALUES (?, ?, ?, ?, ?, ?)
            """,
            id, product.name(), product.price(), product.category(), product.description(), product.imageUrl()
        );

        return Map.of(
            "id", id,
            "name", product.name(),
            "price", product.price(),
            "category", product.category(),
            "description", product.description(),
            "imageUrl", product.imageUrl()
        );
    }

    @PutMapping("/api/products/{id}")
    public Map<String, Object> updateProduct(
            @PathVariable int id,
            @RequestBody Map<String, Object> payload) {
        ValidatedProduct product = validatePayload(payload);

        int updated = jdbcTemplate.update("""
            UPDATE products
            SET name = ?, price = ?, category = ?, description = ?, image_url = ?
            WHERE id = ?
            """,
            product.name(), product.price(), product.category(), product.description(), product.imageUrl(), id
        );

        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
        }

        return Map.of(
            "id", id,
            "name", product.name(),
            "price", product.price(),
            "category", product.category(),
            "description", product.description(),
            "imageUrl", product.imageUrl()
        );
    }

    @DeleteMapping("/api/products/{id}")
    public Map<String, Object> deleteProduct(@PathVariable int id) {
        int deleted = jdbcTemplate.update("DELETE FROM products WHERE id = ?", id);
        if (deleted == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
        }
        return Map.of("id", id, "status", "DELETED");
    }

    @GetMapping("/api/status")
    public String status() {
        return "Product Service is Running";
    }

    private record ValidatedProduct(
        String name,
        BigDecimal price,
        String category,
        String description,
        String imageUrl
    ) {}

    private ValidatedProduct validatePayload(Map<String, Object> payload) {
        String name = String.valueOf(payload.getOrDefault("name", "")).trim();
        String category = String.valueOf(payload.getOrDefault("category", "Electronics")).trim();
        String description = String.valueOf(payload.getOrDefault("description", "")).trim();
        String imageUrl = String.valueOf(payload.getOrDefault("imageUrl", "")).trim();

        if (name.length() < 2 || name.length() > 150) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Product name must be 2 to 150 characters");
        }
        if (category.isBlank() || category.length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Category must be 1 to 80 characters");
        }
        if (description.length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Description cannot exceed 2000 characters");
        }
        if (!imageUrl.isEmpty() && !isSafeImageUrl(imageUrl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image URL must be relative or https://");
        }

        BigDecimal price;
        try {
            Object rawPrice = payload.get("price");
            if (rawPrice == null) {
                throw new NumberFormatException("Missing price");
            }
            price = new BigDecimal(rawPrice.toString().trim()).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid product price");
        }

        if (price.compareTo(BigDecimal.ZERO) <= 0 || price.compareTo(MAX_PRICE) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Price must be greater than 0");
        }

        return new ValidatedProduct(name, price, category, description, imageUrl);
    }

    private boolean isSafeImageUrl(String url) {
        if (url.length() > 500) {
            return false;
        }
        return (url.startsWith("/") && !url.startsWith("//"))
            || url.startsWith("https://");
    }
}

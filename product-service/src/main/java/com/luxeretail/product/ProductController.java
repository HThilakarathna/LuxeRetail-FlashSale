package com.luxeretail.product;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import java.util.Map;

@RestController
public class ProductController {

    private final JdbcTemplate jdbcTemplate;

    public ProductController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/api/products")
    public List<Map<String, Object>> getProducts() {
        return jdbcTemplate.queryForList(
            "SELECT id, name, price FROM products ORDER BY id"
        );
    }

    @GetMapping("/api/status")
    public String status() {
        return "Product Service is Running";
    }
}

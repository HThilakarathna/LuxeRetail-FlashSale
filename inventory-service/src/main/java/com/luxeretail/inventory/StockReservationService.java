package com.luxeretail.inventory;

import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;
import java.util.Map;
import java.util.List;

@Service
public class StockReservationService {

    private final JdbcTemplate jdbc;

    public StockReservationService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public boolean reserve(UUID id, int productId, int quantity) {

        if (productId <= 0 || quantity <= 0) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Invalid reservation"
            );
        }

        int inserted = jdbc.update("""
            INSERT INTO stock_reservations
            (reservation_id, product_id, quantity, status)
            VALUES (?, ?, ?, 'RESERVED')
            ON CONFLICT (reservation_id) DO NOTHING
            """, id, productId, quantity);

        if (inserted == 0) {

            Map<String, Object> existing = jdbc.queryForMap(
                "SELECT * FROM stock_reservations WHERE reservation_id = ? FOR UPDATE",
                id
            );

            if (((Number) existing.get("product_id")).intValue() != productId
                || ((Number) existing.get("quantity")).intValue() != quantity) {
                throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Reservation mismatch"
                );
            }

            return !"RELEASED".equals(existing.get("status"));
        }

        int updated = jdbc.update("""
            UPDATE inventory
            SET available_stock = available_stock - ?
            WHERE product_id = ?
            AND available_stock >= ?
            """, quantity, productId, quantity);

        if (updated == 0) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT, "Insufficient stock"
            );
        }

        return true;
    }

    @Transactional
    public boolean confirm(UUID id) {

        int updated = jdbc.update("""
            UPDATE stock_reservations
            SET status = 'CONFIRMED',
                updated_at = CURRENT_TIMESTAMP
            WHERE reservation_id = ?
            AND status = 'RESERVED'
            """, id);

        if (updated == 1) {
            return true;
        }

        return existsWithStatus(id, "CONFIRMED");
    }

    @Transactional
    public boolean release(UUID id) {

        List<Map<String, Object>> rows = jdbc.queryForList("""
            UPDATE stock_reservations
            SET status = 'RELEASED',
                updated_at = CURRENT_TIMESTAMP
            WHERE reservation_id = ?
            AND status = 'RESERVED'
            RETURNING product_id, quantity
            """, id);

        if (rows.isEmpty()) {
            return existsWithStatus(id, "RELEASED");
        }

        Map<String, Object> row = rows.get(0);

        jdbc.update("""
            UPDATE inventory
            SET available_stock = available_stock + ?
            WHERE product_id = ?
            """, row.get("quantity"), row.get("product_id"));

        return true;
    }

    private boolean existsWithStatus(UUID id, String status) {

        Integer count = jdbc.queryForObject("""
            SELECT COUNT(*) FROM stock_reservations
            WHERE reservation_id = ? AND status = ?
            """, Integer.class, id, status);

        return count != null && count > 0;
    }
}

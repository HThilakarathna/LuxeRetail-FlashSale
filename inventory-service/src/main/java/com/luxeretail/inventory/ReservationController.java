package com.luxeretail.inventory;

import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final StockReservationService service;

    public ReservationController(
            StockReservationService service) {
        this.service = service;
    }

    @PostMapping("/reserve")
    public boolean reserve(
            @RequestParam UUID reservationId,
            @RequestParam int productId,
            @RequestParam int quantity) {

        return service.reserve(
            reservationId, productId, quantity
        );
    }

    @PostMapping("/confirm")
    public boolean confirm(
            @RequestParam UUID reservationId) {

        return service.confirm(reservationId);
    }

    @PostMapping("/release")
    public boolean release(
            @RequestParam UUID reservationId) {

        return service.release(reservationId);
    }
}

package com.luxeretail.order;

import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

@Service
public class PricingService {

    private final RestTemplate restTemplate;

    public PricingService(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public record PriceDetails(
        BigDecimal originalPrice,
        int discountPercentage,
        BigDecimal unitPrice,
        BigDecimal totalAmount
    ) {}

    public PriceDetails calculate(int productId, int quantity) {

        Map[] products = restTemplate.getForObject(
            "http://product-service/api/products",
            Map[].class
        );

        BigDecimal originalPrice = null;

        if (products != null) {
            for (Map product : products) {
                if (((Number) product.get("id")).intValue() == productId) {
                    originalPrice = new BigDecimal(
                        product.get("price").toString()
                    );
                    break;
                }
            }
        }

        if (originalPrice == null) {
            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND, "Product not found"
            );
        }

        int discount = 0;

        Map[] offers = restTemplate.getForObject(
            "http://flash-sale-service/api/flash-sales",
            Map[].class
        );

        if (offers != null) {
            for (Map offer : offers) {
                if (((Number) offer.get("productId")).intValue() == productId
                    && "ACTIVE".equals(offer.get("status"))) {

                    discount = Math.max(discount,
                        ((Number) offer.get("discountPercentage")).intValue()
                    );
                }
            }
        }

        BigDecimal unitPrice = originalPrice
            .multiply(BigDecimal.valueOf(100 - discount))
            .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);

        BigDecimal totalAmount = unitPrice
            .multiply(BigDecimal.valueOf(quantity));

        return new PriceDetails(
            originalPrice,
            discount,
            unitPrice,
            totalAmount
        );
    }
}

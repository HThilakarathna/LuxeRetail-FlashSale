package com.luxeretail.flashsale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FlashSaleServiceTests {

    private static final String SECRET = Base64.getEncoder()
        .encodeToString("flash-sale-secret-32-bytes-key!!".getBytes(StandardCharsets.UTF_8));

    private JdbcTemplate jdbc;
    private FlashSaleController controller;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        controller = new FlashSaleController(jdbc);
    }

    @Test
    void crudAndPriceCalculationsWork() {
        when(jdbc.queryForList(anyString())).thenReturn(List.of(Map.of("saleId", 1, "productId", 1)));
        assertEquals(1, controller.getFlashSales().size());

        when(jdbc.queryForObject(contains("MAX(sale_id)"), eq(Integer.class))).thenReturn(2);
        Map<String, Object> created = controller.createFlashSaleOffer(Map.of(
            "saleName", "Midnight Drop",
            "productId", 1,
            "originalPrice", "5000.00",
            "discountPercentage", 20,
            "durationHours", 12
        ));
        assertEquals(2, created.get("saleId"));
        assertEquals(new BigDecimal("4000.00"), created.get("salePrice"));

        assertThrows(ResponseStatusException.class, () -> controller.createFlashSaleOffer(Map.of(
            "saleName", "Invalid Discount",
            "productId", 1,
            "originalPrice", "5000.00",
            "discountPercentage", 95
        )));

        Instant now = Instant.now();
        when(jdbc.queryForList(contains("WHERE o.sale_id = ?"), eq(1), eq(1))).thenReturn(List.of(Map.of(
            "sale_name", "Global Sale",
            "start_time", Timestamp.from(now.minus(1, ChronoUnit.HOURS)),
            "end_time", Timestamp.from(now.plus(10, ChronoUnit.HOURS)),
            "original_price", new BigDecimal("4500.00"),
            "discount_percentage", 20
        )));

        Map<String, Object> updated = controller.updateFlashSaleOffer(1, 1, Map.of("discountPercentage", 30));
        assertEquals(new BigDecimal("3150.00"), updated.get("salePrice"));

        when(jdbc.update(contains("DELETE FROM sale_offers"), eq(1), eq(1))).thenReturn(1);
        when(jdbc.queryForObject(contains("COUNT(*)"), eq(Integer.class), eq(1))).thenReturn(0);
        assertEquals("DELETED", controller.deleteFlashSaleOffer(1, 1).get("status"));
    }

    @Test
    void interceptorProtectsMutations() throws Exception {
        FlashSaleWebConfig webConfig = new FlashSaleWebConfig(SECRET, "http://localhost:5173");
        List<HandlerInterceptor> captured = new ArrayList<>();
        InterceptorRegistry registry = new InterceptorRegistry() {
            @Override
            public InterceptorRegistration addInterceptor(HandlerInterceptor interceptor) {
                captured.add(interceptor);
                return super.addInterceptor(interceptor);
            }
        };
        webConfig.addInterceptors(registry);
        HandlerInterceptor guard = captured.get(0);

        assertTrue(guard.preHandle(new MockHttpServletRequest("GET", "/api/flash-sales"), new MockHttpServletResponse(), new Object()));

        MockHttpServletResponse unauthRes = new MockHttpServletResponse();
        assertFalse(guard.preHandle(new MockHttpServletRequest("POST", "/api/flash-sales"), unauthRes, new Object()));
        assertEquals(401, unauthRes.getStatus());

        MockHttpServletRequest custReq = new MockHttpServletRequest("POST", "/api/flash-sales");
        custReq.addHeader("Authorization", "Bearer " + sign("CUSTOMER"));
        MockHttpServletResponse custRes = new MockHttpServletResponse();
        assertFalse(guard.preHandle(custReq, custRes, new Object()));
        assertEquals(403, custRes.getStatus());

        MockHttpServletRequest adminReq = new MockHttpServletRequest("POST", "/api/flash-sales");
        adminReq.addHeader("Authorization", "Bearer " + sign("ADMIN"));
        MockHttpServletResponse adminRes = new MockHttpServletResponse();
        assertTrue(guard.preHandle(adminReq, adminRes, new Object()));
    }

    private String sign(String role) throws Exception {
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        String h = enc.encodeToString("{\"alg\":\"HS256\"}".getBytes(StandardCharsets.UTF_8));
        String b = enc.encodeToString((
            "{\"iss\":\"luxeretail\",\"aud\":[\"luxeretail-api\"],\"role\":\"" + role +
            "\",\"exp\":" + (Instant.now().getEpochSecond() + 600) + "}"
        ).getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(Base64.getDecoder().decode(SECRET), "HmacSHA256"));
        String s = enc.encodeToString(mac.doFinal((h + "." + b).getBytes(StandardCharsets.UTF_8)));
        return h + "." + b + "." + s;
    }
}

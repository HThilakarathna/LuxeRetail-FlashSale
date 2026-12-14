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
import java.util.HashMap;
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

    @Test
    void flashSaleControllerAndWebConfigEdgeCasesCovered() throws Exception {
        when(jdbc.update(contains("UPDATE flash_sales SET sale_name"), any(), any(), any(), eq(5))).thenReturn(1);
        Map<String, Object> existingCampaignOffer = controller.createFlashSaleOffer(Map.of(
            "saleId", 5,
            "saleName", "Spring Drop",
            "productId", 2,
            "originalPrice", "2000.00",
            "discountPercentage", 25,
            "startTime", Instant.now().toString(),
            "endTime", Instant.now().plus(5, ChronoUnit.HOURS).toString()
        ));
        assertEquals(5, existingCampaignOffer.get("saleId"));

        when(jdbc.update(contains("UPDATE flash_sales SET sale_name"), any(), any(), any(), eq(6))).thenReturn(0);
        assertEquals(6, controller.createFlashSaleOffer(Map.of(
            "saleId", 6,
            "productId", 2,
            "originalPrice", "1000.00",
            "discountPercentage", 10
        )).get("saleId"));

        when(jdbc.queryForObject(contains("MAX(sale_id)"), eq(Integer.class))).thenReturn(null);
        assertEquals(1, controller.createFlashSaleOffer(Map.of(
            "productId", 2,
            "originalPrice", "1000.00",
            "discountPercentage", 10
        )).get("saleId"));

        assertThrows(ResponseStatusException.class, () -> controller.createFlashSaleOffer(Map.of(
            "saleName", "A", "productId", 1, "originalPrice", "100", "discountPercentage", 10
        )));
        Map<String, Object> missingProduct = new HashMap<>();
        missingProduct.put("saleName", "Valid");
        missingProduct.put("originalPrice", "100");
        missingProduct.put("discountPercentage", 10);
        assertThrows(ResponseStatusException.class, () -> controller.createFlashSaleOffer(missingProduct));
        assertThrows(ResponseStatusException.class, () -> controller.createFlashSaleOffer(Map.of(
            "productId", 0, "originalPrice", "100", "discountPercentage", 10
        )));
        assertThrows(ResponseStatusException.class, () -> controller.createFlashSaleOffer(Map.of(
            "productId", "abc", "originalPrice", "100", "discountPercentage", 10
        )));
        assertThrows(ResponseStatusException.class, () -> controller.createFlashSaleOffer(Map.of(
            "productId", 1, "originalPrice", "100", "discountPercentage", 10, "durationHours", 721
        )));
        assertThrows(ResponseStatusException.class, () -> controller.createFlashSaleOffer(Map.of(
            "productId", 1, "originalPrice", "100", "discountPercentage", 10,
            "startTime", "2026-12-14T10:00:00Z", "endTime", "2026-12-14T09:00:00Z"
        )));
        assertThrows(ResponseStatusException.class, () -> controller.createFlashSaleOffer(Map.of(
            "productId", 1, "originalPrice", "100", "discountPercentage", 10, "startTime", "not-iso"
        )));
        Map<String, Object> nullPrice = new HashMap<>();
        nullPrice.put("productId", 1);
        nullPrice.put("discountPercentage", 10);
        assertThrows(ResponseStatusException.class, () -> controller.createFlashSaleOffer(nullPrice));
        assertThrows(ResponseStatusException.class, () -> controller.createFlashSaleOffer(Map.of(
            "productId", 1, "originalPrice", "0", "discountPercentage", 10
        )));
        assertThrows(ResponseStatusException.class, () -> controller.createFlashSaleOffer(Map.of(
            "productId", 1, "originalPrice", "bad", "discountPercentage", 10
        )));

        when(jdbc.queryForList(contains("WHERE o.sale_id = ?"), eq(99), eq(1))).thenReturn(List.of());
        assertThrows(ResponseStatusException.class, () -> controller.updateFlashSaleOffer(99, 1, Map.of("discountPercentage", 10)));

        Instant now = Instant.now();
        when(jdbc.queryForList(contains("WHERE o.sale_id = ?"), eq(1), eq(1))).thenReturn(List.of(Map.of(
            "sale_name", "Global Sale",
            "start_time", Timestamp.from(now.minus(1, ChronoUnit.HOURS)),
            "end_time", Timestamp.from(now.plus(10, ChronoUnit.HOURS)),
            "original_price", new BigDecimal("4500.00"),
            "discount_percentage", 20
        )));
        assertThrows(ResponseStatusException.class, () -> controller.updateFlashSaleOffer(1, 1, Map.of("discountPercentage", 95)));
        assertThrows(ResponseStatusException.class, () -> controller.updateFlashSaleOffer(1, 1, Map.of("saleName", "X")));
        assertThrows(ResponseStatusException.class, () -> controller.updateFlashSaleOffer(1, 1, Map.of(
            "endTime", now.minus(2, ChronoUnit.HOURS).toString()
        )));
        Map<String, Object> fullUpdate = controller.updateFlashSaleOffer(1, 1, Map.of(
            "saleName", "Mega Flash Sale",
            "originalPrice", "6000.00",
            "endTime", now.plus(20, ChronoUnit.HOURS).toString()
        ));
        assertEquals(new BigDecimal("4800.00"), fullUpdate.get("salePrice"));

        when(jdbc.update(contains("DELETE FROM sale_offers"), eq(99), eq(1))).thenReturn(0);
        assertThrows(ResponseStatusException.class, () -> controller.deleteFlashSaleOffer(99, 1));

        when(jdbc.update(contains("DELETE FROM sale_offers"), eq(1), eq(2))).thenReturn(1);
        when(jdbc.queryForObject(contains("COUNT(*)"), eq(Integer.class), eq(1))).thenReturn(2);
        assertEquals("DELETED", controller.deleteFlashSaleOffer(1, 2).get("status"));

        String shortB64 = Base64.getEncoder().encodeToString("short".getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () -> new FlashSaleWebConfig(shortB64, ""));

        FlashSaleWebConfig blankCfg = new FlashSaleWebConfig("", "http://localhost:5173");
        blankCfg.addCorsMappings(new org.springframework.web.servlet.config.annotation.CorsRegistry());

        List<HandlerInterceptor> blankGuards = new ArrayList<>();
        blankCfg.addInterceptors(new InterceptorRegistry() {
            @Override
            public InterceptorRegistration addInterceptor(HandlerInterceptor interceptor) {
                blankGuards.add(interceptor);
                return super.addInterceptor(interceptor);
            }
        });
        HandlerInterceptor blankGuard = blankGuards.get(0);
        assertTrue(blankGuard.preHandle(new MockHttpServletRequest("HEAD", "/api/flash-sales"), new MockHttpServletResponse(), new Object()));
        assertTrue(blankGuard.preHandle(new MockHttpServletRequest("OPTIONS", "/api/flash-sales"), new MockHttpServletResponse(), new Object()));
        MockHttpServletResponse blankSecretRes = new MockHttpServletResponse();
        MockHttpServletRequest adminReq = new MockHttpServletRequest("POST", "/api/flash-sales");
        adminReq.addHeader("Authorization", "Bearer " + sign("ADMIN"));
        assertFalse(blankGuard.preHandle(adminReq, blankSecretRes, new Object()));
        assertEquals(401, blankSecretRes.getStatus());

        FlashSaleWebConfig webConfig = new FlashSaleWebConfig(SECRET, "http://localhost:5173");
        List<HandlerInterceptor> guards = new ArrayList<>();
        webConfig.addInterceptors(new InterceptorRegistry() {
            @Override
            public InterceptorRegistration addInterceptor(HandlerInterceptor interceptor) {
                guards.add(interceptor);
                return super.addInterceptor(interceptor);
            }
        });
        HandlerInterceptor guard = guards.get(0);

        for (String badAuth : List.of(
            "Bearer bad",
            "Bearer a.b",
            "Bearer " + signCustom("RS256", "luxeretail", "\"luxeretail-api\"", 600, SECRET),
            "Bearer " + signCustom("HS256", "luxeretail", "\"luxeretail-api\"", -60, SECRET),
            "Bearer " + signCustom("HS256", "other", "\"luxeretail-api\"", 600, SECRET),
            "Bearer " + signCustom("HS256", "luxeretail", "\"other\"", 600, SECRET),
            "Bearer " + signCustom("HS256", "luxeretail", "\"luxeretail-api\"", 600,
                Base64.getEncoder().encodeToString("different-flash-sale-secret-32-b".getBytes(StandardCharsets.UTF_8)))
        )) {
            MockHttpServletRequest req = new MockHttpServletRequest("DELETE", "/api/flash-sales/1/offers/1");
            req.addHeader("Authorization", badAuth);
            MockHttpServletResponse res = new MockHttpServletResponse();
            assertFalse(guard.preHandle(req, res, new Object()));
            assertEquals(401, res.getStatus());
        }

        MockHttpServletRequest stringAudReq = new MockHttpServletRequest("PUT", "/api/flash-sales/1/offers/1");
        stringAudReq.addHeader("Authorization", "Bearer " + signCustom("HS256", "luxeretail", "\"luxeretail-api\"", 600, SECRET));
        assertTrue(guard.preHandle(stringAudReq, new MockHttpServletResponse(), new Object()));
    }

    private String signCustom(String alg, String iss, String audJson, long ttl, String keyB64) throws Exception {
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        String h = enc.encodeToString(("{\"alg\":\"" + alg + "\"}").getBytes(StandardCharsets.UTF_8));
        String b = enc.encodeToString((
            "{\"iss\":\"" + iss + "\",\"aud\":" + audJson + ",\"role\":\"ADMIN\"," +
            "\"exp\":" + (Instant.now().getEpochSecond() + ttl) + "}"
        ).getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(Base64.getDecoder().decode(keyB64), "HmacSHA256"));
        return h + "." + b + "." + enc.encodeToString(mac.doFinal((h + "." + b).getBytes(StandardCharsets.UTF_8)));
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

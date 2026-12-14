package com.luxeretail.product;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProductServiceTests {

    private static final String TEST_SECRET = Base64.getEncoder()
        .encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));

    private JdbcTemplate jdbc;
    private ProductController controller;
    private ProductAccessFilter filter;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        controller = new ProductController(jdbc);
        filter = new ProductAccessFilter(TEST_SECRET, "http://localhost:5173");
    }

    @Test
    void listAndSingleProductAndStatusWork() {
        controller.migrateProductColumns();
        when(jdbc.queryForList(anyString())).thenReturn(
            List.of(Map.of("id", 1, "name", "Wireless Headphones", "price", new BigDecimal("4500.00")))
        );
        assertEquals(1, controller.getProducts().size());
        assertEquals("Product Service is Running", controller.status());

        when(jdbc.queryForList(anyString(), eq(1))).thenReturn(
            List.of(Map.of("id", 1, "name", "Wireless Headphones"))
        );
        assertEquals("Wireless Headphones", controller.getProductById(1).get("name"));

        when(jdbc.queryForList(anyString(), eq(99))).thenReturn(List.of());
        assertThrows(ResponseStatusException.class, () -> controller.getProductById(99));
    }

    @Test
    void createUpdateDeleteAndValidationWork() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(9);
        Map<String, Object> created = controller.createProduct(Map.of(
            "name", "Reference DAC",
            "price", "14500.50",
            "category", "Audio",
            "description", "Balanced desktop DAC",
            "imageUrl", "/products/headphones.svg"
        ));
        assertEquals(9, created.get("id"));
        assertEquals(new BigDecimal("14500.50"), created.get("price"));

        when(jdbc.update(anyString(), any(), any(), any(), any(), any(), eq(9))).thenReturn(1);
        Map<String, Object> updated = controller.updateProduct(9, Map.of(
            "name", "Reference DAC MkII",
            "price", "15000",
            "category", "Audio",
            "description", "Updated",
            "imageUrl", "https://example.com/dac.png"
        ));
        assertEquals("Reference DAC MkII", updated.get("name"));

        when(jdbc.update(anyString(), eq(9))).thenReturn(1);
        assertEquals("DELETED", controller.deleteProduct(9).get("status"));

        assertThrows(ResponseStatusException.class, () -> controller.createProduct(Map.of(
            "name", "X",
            "price", "100"
        )));
        assertThrows(ResponseStatusException.class, () -> controller.createProduct(Map.of(
            "name", "Valid Name",
            "price", "-5"
        )));
        assertThrows(ResponseStatusException.class, () -> controller.createProduct(Map.of(
            "name", "XSS Image",
            "price", "100",
            "imageUrl", "javascript:alert(1)"
        )));
    }

    @Test
    void filterEnforcesCorsAndAdminJwt() throws Exception {
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest optionsReq = new MockHttpServletRequest("OPTIONS", "/api/products");
        optionsReq.addHeader("Origin", "http://localhost:5173");
        MockHttpServletResponse optionsRes = new MockHttpServletResponse();
        filter.doFilter(optionsReq, optionsRes, chain);
        assertEquals(204, optionsRes.getStatus());
        assertEquals("http://localhost:5173", optionsRes.getHeader("Access-Control-Allow-Origin"));

        MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/api/products");
        MockHttpServletResponse getRes = new MockHttpServletResponse();
        filter.doFilter(getReq, getRes, chain);
        assertEquals(200, getRes.getStatus());

        MockHttpServletRequest unauthPost = new MockHttpServletRequest("POST", "/api/products");
        MockHttpServletResponse unauthRes = new MockHttpServletResponse();
        filter.doFilter(unauthPost, unauthRes, chain);
        assertEquals(401, unauthRes.getStatus());

        MockHttpServletRequest customerPost = new MockHttpServletRequest("POST", "/api/products");
        customerPost.addHeader("Authorization", "Bearer " + signJwt("CUSTOMER", Instant.now().getEpochSecond() + 300));
        MockHttpServletResponse customerRes = new MockHttpServletResponse();
        filter.doFilter(customerPost, customerRes, chain);
        assertEquals(403, customerRes.getStatus());

        MockHttpServletRequest adminPost = new MockHttpServletRequest("POST", "/api/products");
        adminPost.addHeader("Authorization", "Bearer " + signJwt("ADMIN", Instant.now().getEpochSecond() + 300));
        MockHttpServletResponse adminRes = new MockHttpServletResponse();
        filter.doFilter(adminPost, adminRes, chain);
        assertEquals(200, adminRes.getStatus());
    }

    private String signJwt(String role, long exp) throws Exception {
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        String h = enc.encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String p = enc.encodeToString((
            "{\"iss\":\"luxeretail\",\"sub\":\"11111111-1111-1111-1111-111111111111\"," +
            "\"aud\":[\"luxeretail-api\"],\"role\":\"" + role + "\",\"exp\":" + exp + "}"
        ).getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(Base64.getDecoder().decode(TEST_SECRET), "HmacSHA256"));
        String sig = enc.encodeToString(mac.doFinal((h + "." + p).getBytes(StandardCharsets.UTF_8)));
        return h + "." + p + "." + sig;
    }
}

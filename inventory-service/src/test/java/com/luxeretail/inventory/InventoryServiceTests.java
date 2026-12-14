package com.luxeretail.inventory;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InventoryServiceTests {

    private static final String KEY_B64 = Base64.getEncoder()
        .encodeToString("abcdef0123456789abcdef0123456789".getBytes(StandardCharsets.UTF_8));

    private JdbcTemplate jdbc;
    private InventoryController controller;
    private StockReservationService reservationService;
    private InternalApiFilter filter;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        controller = new InventoryController(jdbc);
        reservationService = new StockReservationService(jdbc);
        filter = new InternalApiFilter(KEY_B64, KEY_B64, "http://localhost:5173");
    }

    @Test
    @SuppressWarnings("unchecked")
    void inventoryControllerOperationsWork() {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(1))).thenReturn(List.of(42));
        Map<String, Object> stock = controller.getStock(1);
        assertEquals(42, stock.get("availableStock"));

        when(jdbc.query(anyString(), any(RowMapper.class), eq(404))).thenReturn(List.of());
        assertThrows(ResponseStatusException.class, () -> controller.getStock(404));

        Map<String, Object> updated = controller.upsertStock(2, Map.of("availableStock", 80));
        assertEquals(80, updated.get("availableStock"));

        assertThrows(ResponseStatusException.class, () -> controller.upsertStock(2, Map.of("availableStock", -1)));

        when(jdbc.queryForList(anyString())).thenReturn(List.of());
        assertNotNull(controller.getAdminInventoryDetails().get("items"));

        when(jdbc.update(anyString(), eq(5))).thenReturn(1);
        assertEquals("DELETED", controller.deleteInventoryRecord(5).get("status"));
    }

    @Test
    void stockReservationLifecycleWorks() {
        UUID id = UUID.randomUUID();
        when(jdbc.update(contains("INSERT INTO stock_reservations"), eq(id), eq(1), eq(2))).thenReturn(1);
        when(jdbc.update(contains("UPDATE inventory"), eq(2), eq(1), eq(2))).thenReturn(1);
        assertTrue(reservationService.reserve(id, 1, 2));

        when(jdbc.update(contains("SET status = 'CONFIRMED'"), eq(id))).thenReturn(1);
        assertTrue(reservationService.confirm(id));

        when(jdbc.queryForList(contains("SET status = 'RELEASED'"), eq(id)))
            .thenReturn(List.of(Map.of("product_id", 1, "quantity", 2)));
        assertTrue(reservationService.release(id));

        assertThrows(ResponseStatusException.class, () -> reservationService.reserve(id, 1, 0));
    }

    @Test
    void internalAndAdminFilterEnforced() throws Exception {
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest badInternal = new MockHttpServletRequest("POST", "/api/reservations/reserve");
        MockHttpServletResponse badInternalRes = new MockHttpServletResponse();
        filter.doFilter(badInternal, badInternalRes, chain);
        assertEquals(403, badInternalRes.getStatus());

        MockHttpServletRequest goodInternal = new MockHttpServletRequest("POST", "/api/reservations/reserve");
        goodInternal.addHeader("X-Internal-Key", KEY_B64);
        MockHttpServletResponse goodInternalRes = new MockHttpServletResponse();
        filter.doFilter(goodInternal, goodInternalRes, chain);
        assertEquals(200, goodInternalRes.getStatus());

        MockHttpServletRequest customerPut = new MockHttpServletRequest("PUT", "/api/inventory/1");
        customerPut.addHeader("Authorization", "Bearer " + makeToken("CUSTOMER"));
        MockHttpServletResponse customerPutRes = new MockHttpServletResponse();
        filter.doFilter(customerPut, customerPutRes, chain);
        assertEquals(403, customerPutRes.getStatus());

        MockHttpServletRequest adminPut = new MockHttpServletRequest("PUT", "/api/inventory/1");
        adminPut.addHeader("Authorization", "Bearer " + makeToken("ADMIN"));
        MockHttpServletResponse adminPutRes = new MockHttpServletResponse();
        filter.doFilter(adminPut, adminPutRes, chain);
        assertEquals(200, adminPutRes.getStatus());
    }

    private String makeToken(String role) throws Exception {
        Base64.Encoder url = Base64.getUrlEncoder().withoutPadding();
        String head = url.encodeToString("{\"alg\":\"HS256\"}".getBytes(StandardCharsets.UTF_8));
        String claims = url.encodeToString((
            "{\"iss\":\"luxeretail\",\"aud\":\"luxeretail-api\",\"role\":\"" + role +
            "\",\"exp\":" + (Instant.now().getEpochSecond() + 600) + "}"
        ).getBytes(StandardCharsets.UTF_8));
        Mac hmac = Mac.getInstance("HmacSHA256");
        hmac.init(new SecretKeySpec(Base64.getDecoder().decode(KEY_B64), "HmacSHA256"));
        String sig = url.encodeToString(hmac.doFinal((head + "." + claims).getBytes(StandardCharsets.UTF_8)));
        return head + "." + claims + "." + sig;
    }
}

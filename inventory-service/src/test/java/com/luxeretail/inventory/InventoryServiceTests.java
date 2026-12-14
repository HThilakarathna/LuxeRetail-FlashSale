package com.luxeretail.inventory;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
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

    @Test
    void inventoryControllerAndReservationControllerEdgeCasesWork() throws Exception {
        doAnswer(invocation -> {
            RowCallbackHandler handler = invocation.getArgument(1);
            ResultSet rs = mock(ResultSet.class);
            when(rs.getInt("product_id")).thenReturn(1);
            when(rs.getInt("available_stock")).thenReturn(50);
            handler.processRow(rs);
            return null;
        }).when(jdbc).query(contains("FROM inventory ORDER BY product_id"), any(RowCallbackHandler.class));
        assertEquals(50, controller.getInventory().get(1));

        assertThrows(ResponseStatusException.class, () -> controller.upsertStock(0, Map.of("availableStock", 10)));
        assertThrows(ResponseStatusException.class, () -> controller.upsertStock(1, new HashMap<>()));
        assertThrows(ResponseStatusException.class, () -> controller.upsertStock(1, Map.of("availableStock", "abc")));
        assertThrows(ResponseStatusException.class, () -> controller.upsertStock(1, Map.of("availableStock", 100001)));

        when(jdbc.update(anyString(), eq(99))).thenReturn(0);
        assertThrows(ResponseStatusException.class, () -> controller.deleteInventoryRecord(99));

        when(jdbc.update(anyString(), eq(10))).thenThrow(new DataIntegrityViolationException("fk"));
        assertThrows(ResponseStatusException.class, () -> controller.deleteInventoryRecord(10));

        ReservationController resController = new ReservationController(reservationService);
        UUID id = UUID.randomUUID();
        when(jdbc.update(contains("INSERT INTO stock_reservations"), eq(id), eq(1), eq(2))).thenReturn(1);
        when(jdbc.update(contains("UPDATE inventory"), eq(2), eq(1), eq(2))).thenReturn(1);
        assertTrue(resController.reserve(id, 1, 2));

        when(jdbc.update(contains("SET status = 'CONFIRMED'"), eq(id))).thenReturn(1);
        assertTrue(resController.confirm(id));

        when(jdbc.queryForList(contains("SET status = 'RELEASED'"), eq(id)))
            .thenReturn(List.of(Map.of("product_id", 1, "quantity", 2)));
        assertTrue(resController.release(id));
    }

    @Test
    void reservationIdempotencyAndFailureBranchesWork() {
        UUID id = UUID.randomUUID();
        assertThrows(ResponseStatusException.class, () -> reservationService.reserve(id, 0, 1));

        when(jdbc.update(contains("INSERT INTO stock_reservations"), eq(id), eq(1), eq(2))).thenReturn(0);
        when(jdbc.queryForMap(contains("FROM stock_reservations"), eq(id)))
            .thenReturn(Map.of("product_id", 1, "quantity", 2, "status", "RESERVED"));
        assertTrue(reservationService.reserve(id, 1, 2));

        when(jdbc.queryForMap(contains("FROM stock_reservations"), eq(id)))
            .thenReturn(Map.of("product_id", 1, "quantity", 2, "status", "RELEASED"));
        assertFalse(reservationService.reserve(id, 1, 2));

        when(jdbc.queryForMap(contains("FROM stock_reservations"), eq(id)))
            .thenReturn(Map.of("product_id", 2, "quantity", 2, "status", "RESERVED"));
        assertThrows(ResponseStatusException.class, () -> reservationService.reserve(id, 1, 2));

        when(jdbc.queryForMap(contains("FROM stock_reservations"), eq(id)))
            .thenReturn(Map.of("product_id", 1, "quantity", 5, "status", "RESERVED"));
        assertThrows(ResponseStatusException.class, () -> reservationService.reserve(id, 1, 2));

        when(jdbc.update(contains("INSERT INTO stock_reservations"), eq(id), eq(1), eq(2))).thenReturn(1);
        when(jdbc.update(contains("UPDATE inventory"), eq(2), eq(1), eq(2))).thenReturn(0);
        assertThrows(ResponseStatusException.class, () -> reservationService.reserve(id, 1, 2));

        when(jdbc.update(contains("SET status = 'CONFIRMED'"), eq(id))).thenReturn(0);
        when(jdbc.queryForObject(contains("SELECT COUNT(*)"), eq(Integer.class), eq(id), eq("CONFIRMED")))
            .thenReturn(1, 0, null);
        assertTrue(reservationService.confirm(id));
        assertFalse(reservationService.confirm(id));
        assertFalse(reservationService.confirm(id));

        when(jdbc.queryForList(contains("SET status = 'RELEASED'"), eq(id))).thenReturn(List.of());
        when(jdbc.queryForObject(contains("SELECT COUNT(*)"), eq(Integer.class), eq(id), eq("RELEASED")))
            .thenReturn(1, 0);
        assertTrue(reservationService.release(id));
        assertFalse(reservationService.release(id));
    }

    @Test
    void internalApiFilterEdgeCasesCovered() throws Exception {
        String shortB64 = Base64.getEncoder().encodeToString("short".getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () -> new InternalApiFilter(shortB64, KEY_B64, ""));
        assertThrows(IllegalArgumentException.class, () -> new InternalApiFilter(KEY_B64, shortB64, ""));

        InternalApiFilter noJwtFilter = new InternalApiFilter(KEY_B64, "", "http://localhost:5173");
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest optReq = new MockHttpServletRequest("OPTIONS", "/api/inventory");
        optReq.addHeader("Origin", "http://localhost:5173");
        MockHttpServletResponse optRes = new MockHttpServletResponse();
        noJwtFilter.doFilter(optReq, optRes, chain);
        assertEquals(204, optRes.getStatus());
        assertEquals("http://localhost:5173", optRes.getHeader("Access-Control-Allow-Origin"));

        MockHttpServletResponse getRes = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/api/inventory"), getRes, chain);
        assertEquals(200, getRes.getStatus());

        MockHttpServletResponse headRes = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("HEAD", "/api/inventory"), headRes, chain);
        assertEquals(200, headRes.getStatus());

        MockHttpServletResponse unknownPostRes = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("POST", "/api/inventory/1"), unknownPostRes, chain);
        assertEquals(403, unknownPostRes.getStatus());

        MockHttpServletRequest wrongKeyReq = new MockHttpServletRequest("POST", "/api/reservations/reserve");
        wrongKeyReq.addHeader("X-Internal-Key", "wrong-key");
        MockHttpServletResponse wrongKeyRes = new MockHttpServletResponse();
        filter.doFilter(wrongKeyReq, wrongKeyRes, chain);
        assertEquals(403, wrongKeyRes.getStatus());

        MockHttpServletRequest adminNoJwt = new MockHttpServletRequest("DELETE", "/api/inventory/admin/1");
        adminNoJwt.addHeader("Authorization", "Bearer " + makeToken("ADMIN"));
        MockHttpServletResponse noJwtRes = new MockHttpServletResponse();
        noJwtFilter.doFilter(adminNoJwt, noJwtRes, chain);
        assertEquals(401, noJwtRes.getStatus());

        for (String badAuth : List.of(
            "",
            "Basic abc",
            "Bearer badformat",
            "Bearer a.b.c.d",
            "Bearer " + makeCustomToken("RS256", "luxeretail", "\"luxeretail-api\"", 600, KEY_B64),
            "Bearer " + makeCustomToken("HS256", "luxeretail", "\"luxeretail-api\"", -60, KEY_B64),
            "Bearer " + makeCustomToken("HS256", "wrong-iss", "\"luxeretail-api\"", 600, KEY_B64),
            "Bearer " + makeCustomToken("HS256", "luxeretail", "\"wrong-aud\"", 600, KEY_B64),
            "Bearer " + makeCustomToken("HS256", "luxeretail", "\"luxeretail-api\"", 600,
                Base64.getEncoder().encodeToString("other-32-byte-signing-key-123456".getBytes(StandardCharsets.UTF_8)))
        )) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/inventory/admin/details");
            if (!badAuth.isEmpty()) {
                req.addHeader("Authorization", badAuth);
            }
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            assertEquals(401, res.getStatus());
        }

        MockHttpServletRequest stringAudReq = new MockHttpServletRequest("GET", "/api/inventory/admin/details");
        stringAudReq.addHeader("Authorization", "Bearer " + makeCustomToken("HS256", "luxeretail", "\"luxeretail-api\"", 600, KEY_B64));
        MockHttpServletResponse stringAudRes = new MockHttpServletResponse();
        filter.doFilter(stringAudReq, stringAudRes, chain);
        assertEquals(200, stringAudRes.getStatus());
    }

    private String makeCustomToken(String alg, String iss, String audJson, long ttl, String signingKeyB64) throws Exception {
        Base64.Encoder url = Base64.getUrlEncoder().withoutPadding();
        String head = url.encodeToString(("{\"alg\":\"" + alg + "\"}").getBytes(StandardCharsets.UTF_8));
        String claims = url.encodeToString((
            "{\"iss\":\"" + iss + "\",\"aud\":" + audJson + ",\"role\":\"ADMIN\"," +
            "\"exp\":" + (Instant.now().getEpochSecond() + ttl) + "}"
        ).getBytes(StandardCharsets.UTF_8));
        Mac hmac = Mac.getInstance("HmacSHA256");
        hmac.init(new SecretKeySpec(Base64.getDecoder().decode(signingKeyB64), "HmacSHA256"));
        String sig = url.encodeToString(hmac.doFinal((head + "." + claims).getBytes(StandardCharsets.UTF_8)));
        return head + "." + claims + "." + sig;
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

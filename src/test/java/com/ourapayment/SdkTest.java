package com.ourapayment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SdkTest {
    private static final String SECRET = "whsec_test_secret_key_123456789";

    private static long now() {
        return System.currentTimeMillis() / 1000L;
    }

    private static String v1(String payload, long ts, String secret) {
        return Webhooks.hmacSha256Hex(secret, ts + "." + payload);
    }

    // --- Webhooks

    @Test
    void webhookAcceptsFreshAndRejectsBad() {
        long t = now();
        String p = "{\"id\":\"evt_1\"}";
        assertTrue(Webhooks.verify(p, "t=" + t + ",v1=" + v1(p, t, SECRET), SECRET));
        assertFalse(Webhooks.verify(p + " ", "t=" + t + ",v1=" + v1(p, t, SECRET), SECRET));
        assertFalse(Webhooks.verify(p, "t=" + t + ",v1=" + v1(p, t, "wrong"), SECRET));
        assertFalse(Webhooks.verify(p, "t=" + (t - 600) + ",v1=" + v1(p, t - 600, SECRET), SECRET));
        assertFalse(Webhooks.verify(p, "garbage", SECRET));
        assertFalse(Webhooks.verify(p, "", SECRET));
        assertEquals(p, Webhooks.constructEvent(p, "t=" + t + ",v1=" + v1(p, t, SECRET), SECRET));
        OuraException e = assertThrows(OuraException.class, () -> Webhooks.constructEvent(p, "t=1,v1=dead", SECRET));
        assertEquals("INVALID_SIGNATURE", e.getCode());
    }

    @Test
    void webhookAcceptsAnyV1DuringRotation() {
        long t = now();
        String p = "{\"id\":\"evt_2\"}";
        String good = v1(p, t, SECRET);
        String other = v1(p, t, "whsec_other");
        assertTrue(Webhooks.verify(p, "t=" + t + ",v1=" + other + ",v1=" + good, SECRET));
        assertTrue(Webhooks.verify(p, "t=" + t + ",v1=" + good + ",v1=" + other, SECRET));
        assertFalse(Webhooks.verify(p, "t=" + t + ",v1=" + other, SECRET));
    }

    // --- Return URL

    private static Map<String, Object> signedReturn(Map<String, String> over) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("payment_id", "pay_1");
        p.put("status", "succeeded");
        p.put("amount", "12550");
        p.put("currency", "NPR");
        p.put("method", "esewa");
        p.put("reference", "order_42");
        p.put("timestamp", String.valueOf(now()));
        p.putAll(over);
        String canonical = String.join("|", p.get("payment_id"), p.get("status"), p.get("amount"), p.get("currency"),
                p.getOrDefault("method", ""), p.getOrDefault("reference", ""), p.get("timestamp"));
        Map<String, Object> out = new HashMap<>(p);
        out.put("signature", Webhooks.hmacSha256Hex(SECRET, canonical));
        return out;
    }

    @Test
    void returnSignature() {
        assertTrue(Returns.verify(signedReturn(Map.of()), SECRET));
        Map<String, Object> servletStyle = new HashMap<>();
        signedReturn(Map.of()).forEach((k, v) -> servletStyle.put(k, new String[] {(String) v}));
        assertTrue(Returns.verify(servletStyle, SECRET), "String[] values from getParameterMap()");
        Map<String, Object> noRef = signedReturn(Map.of("method", "", "reference", ""));
        noRef.remove("method");
        noRef.remove("reference");
        assertTrue(Returns.verify(noRef, SECRET), "missing method/reference sign as empty");
        Map<String, Object> changed = signedReturn(Map.of());
        changed.put("status", "failed");
        assertFalse(Returns.verify(changed, SECRET));
        assertFalse(Returns.verify(signedReturn(Map.of()), "whsec_wrong"));
        assertFalse(Returns.verify(signedReturn(Map.of("timestamp", String.valueOf(now() - 3600))), SECRET));
        Map<String, Object> repeated = signedReturn(Map.of());
        repeated.put("status", new String[] {"succeeded", "succeeded"});
        assertFalse(Returns.verify(repeated, SECRET));
    }

    // --- Client against a local fake API

    private static final class Seen {
        String method;
        String uri;
        String body;
        Map<String, List<String>> headers;
    }

    private HttpServer server;
    private final List<Seen> seen = new ArrayList<>();
    private final List<Object[]> replies = new ArrayList<>(); // {status, body, requestId}
    private OuraClient client;

    @BeforeEach
    void start() throws IOException {
        OuraClient.backoffUnitMillis = 0;
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            Seen s = new Seen();
            s.method = exchange.getRequestMethod();
            s.uri = exchange.getRequestURI().toString();
            s.body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            s.headers = exchange.getRequestHeaders();
            seen.add(s);
            Object[] r = replies.size() > 1 ? replies.remove(0) : replies.get(0);
            if (r[2] != null) {
                exchange.getResponseHeaders().add("X-Request-Id", (String) r[2]);
            }
            byte[] out = ((String) r[1]).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders((Integer) r[0], out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.start();
        client = new OuraClient("sk_test_abc", "http://127.0.0.1:" + server.getAddress().getPort(), Duration.ofSeconds(5), 2);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private void reply(int status, String body, String requestId) {
        replies.add(new Object[] {status, body, requestId});
    }

    private static String header(Seen s, String name) {
        List<String> v = s.headers.get(name);
        return v == null ? null : v.get(0);
    }

    @Test
    void createSendsKeyIdempotencyBodyAndGivesLongs() {
        reply(201, "{\"id\":\"pay_1\",\"amount\":5000}", null);
        Map<String, Object> params = Payments.params();
        params.put("amount", 5000);
        params.put("methods", List.of("esewa"));
        Map<String, Object> p = client.payments.create(params, "order-1");
        assertEquals("pay_1", p.get("id"));
        assertEquals(5000L, p.get("amount"), "amount is a Long, not 5000.0");
        Seen s = seen.get(0);
        assertEquals("POST", s.method);
        assertEquals("/v1/payments", s.uri);
        assertEquals("Bearer sk_test_abc", header(s, "Authorization"));
        assertEquals("order-1", header(s, "Idempotency-key"));
        assertTrue(header(s, "User-agent").startsWith("ourapayment-java/"));
        assertEquals("{\"amount\":5000,\"methods\":[\"esewa\"]}", s.body);
    }

    @Test
    void errorsCarryCodeStatusDetailsAndRequestId() {
        reply(400, "{\"error\":{\"code\":\"VALIDATION_ERROR\",\"message\":\"bad\",\"details\":{\"field\":\"amount\"}}}", "req_9");
        OuraException e = assertThrows(OuraException.class, () -> client.payments.retrieve("pay_x"));
        assertEquals("VALIDATION_ERROR", e.getCode());
        assertEquals(400, e.getStatus());
        assertEquals("req_9", e.getRequestId());
        assertEquals(Map.of("field", "amount"), e.getDetails());
    }

    @Test
    void getIsRetriedCancelIsNot() {
        reply(503, "{}", null);
        reply(200, "{\"data\":[],\"has_more\":false}", null);
        Map<String, Object> page = client.payments.list(5, null);
        assertEquals(false, page.get("has_more"));
        assertEquals(2, seen.size());
        assertEquals("/v1/payments?limit=5", seen.get(1).uri);

        seen.clear();
        replies.clear();
        reply(503, "{}", null);
        assertThrows(OuraException.class, () -> client.payments.cancel("pay_1"));
        assertEquals(1, seen.size());
    }

    @Test
    void refunds() {
        reply(201, "{\"id\":\"rf_1\"}", null);
        reply(200, "{\"data\":[]}", null);
        Map<String, Object> rf = client.refunds.create("pay_1", 1000, "damaged", null);
        assertEquals("rf_1", rf.get("id"));
        Seen s = seen.get(0);
        assertEquals("/v1/payments/pay_1/refunds", s.uri);
        assertTrue(header(s, "Idempotency-key").length() >= 8);
        assertEquals("{\"amount\":1000,\"reason\":\"damaged\"}", s.body);
        assertEquals(List.of(), client.refunds.list("pay_1").get("data"));
    }

    @Test
    void plainHttpRefused() {
        assertThrows(OuraException.class, () -> new OuraClient("sk_test_abc", "http://api.example.com", Duration.ofSeconds(5), 2));
    }
}

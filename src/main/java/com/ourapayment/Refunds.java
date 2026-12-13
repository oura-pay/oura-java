package com.ourapayment;

import java.util.LinkedHashMap;
import java.util.Map;

/** Refunds of a succeeded payment. */
public class Refunds {
    private final OuraClient client;

    Refunds(OuraClient client) {
        this.client = client;
    }

    /**
     * Refund part or all of a succeeded payment (amount in paisa). A random Idempotency-Key is used if
     * you pass null, so an automatic retry never refunds twice.
     */
    public Map<String, Object> create(String paymentId, long amount, String reason, String idempotencyKey) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", amount);
        if (reason != null) {
            body.put("reason", reason);
        }
        return client.request("POST", "/v1/payments/" + OuraClient.encode(paymentId) + "/refunds", null, body,
                idempotencyKey != null ? idempotencyKey : OuraClient.newIdempotencyKey());
    }

    public Map<String, Object> create(String paymentId, long amount) {
        return create(paymentId, amount, null, null);
    }

    /** {"data": [...]} with the payment's refunds. */
    public Map<String, Object> list(String paymentId) {
        return client.request("GET", "/v1/payments/" + OuraClient.encode(paymentId) + "/refunds", null, null, null);
    }
}

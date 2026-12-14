package com.ourapayment;

import java.util.LinkedHashMap;
import java.util.Map;

/** Payments: create one, send the customer to its checkout_url, confirm with the webhook. */
public class Payments {
    private final OuraClient client;

    Payments(OuraClient client) {
        this.client = client;
    }

    /**
     * Create a payment. params: amount (paisa), methods (esewa, khalti, fonepay) and optional currency,
     * reference, description, metadata, return_url, expires_in. A random Idempotency-Key is used if
     * you pass null (pass your order ID to make a retry return the same payment).
     */
    public Map<String, Object> create(Map<String, Object> params, String idempotencyKey) {
        return client.request("POST", "/v1/payments", null, params,
                idempotencyKey != null ? idempotencyKey : OuraClient.newIdempotencyKey());
    }

    public Map<String, Object> create(Map<String, Object> params) {
        return create(params, null);
    }

    public Map<String, Object> retrieve(String id) {
        return client.request("GET", "/v1/payments/" + OuraClient.encode(id), null, null, null);
    }

    /** One page: {"data": [...], "has_more": bool}. Pass the last ID as startingAfter. */
    public Map<String, Object> list(Integer limit, String startingAfter) {
        StringBuilder query = new StringBuilder();
        if (limit != null) {
            query.append("limit=").append(limit);
        }
        if (startingAfter != null) {
            if (query.length() > 0) {
                query.append('&');
            }
            query.append("starting_after=").append(OuraClient.encode(startingAfter));
        }
        return client.request("GET", "/v1/payments", query.toString(), null, null);
    }

    /** Cancel a payment that is not paid yet (status created or pending). */
    public Map<String, Object> cancel(String id) {
        return client.request("POST", "/v1/payments/" + OuraClient.encode(id) + "/cancel", null, null, null);
    }

    /** Small helper to build the params map fluently. */
    public static Map<String, Object> params() {
        return new LinkedHashMap<>();
    }
}

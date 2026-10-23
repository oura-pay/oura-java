package money.oura;

import java.util.LinkedHashMap;
import java.util.Map;

public class Payments {
    private final OuraClient client;

    Payments(OuraClient client) {
        this.client = client;
    }

    /** Create a payment. Auto-generates a UUID Idempotency-Key if null. */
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

    public Map<String, Object> cancel(String id) {
        return client.request("POST", "/v1/payments/" + OuraClient.encode(id) + "/cancel", null, null, null);
    }

    /** Small helper to build the params map fluently. */
    public static Map<String, Object> params() {
        return new LinkedHashMap<>();
    }
}

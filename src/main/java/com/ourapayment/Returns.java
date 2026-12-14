package com.ourapayment;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.StringJoiner;

/** Checks the signed query parameters OuraPayment adds to your return_url. */
public final class Returns {
    public static final long DEFAULT_TOLERANCE_SECONDS = 600;
    private static final String[] FIELDS = {"payment_id", "status", "amount", "currency", "method", "reference", "timestamp"};

    private Returns() {
    }

    /**
     * Pass the query parameters (a servlet's request.getParameterMap() works: values may be String or
     * String[]) and your webhook secret. Only trust "status" when this returns true, and still let the
     * webhook mark the order paid. Find the order by payment_id or reference, never by a parameter you
     * added yourself.
     */
    public static boolean verify(Map<String, ?> params, String secret, long toleranceSeconds) {
        if (params == null || secret == null || secret.isEmpty()) {
            return false;
        }
        StringJoiner canonical = new StringJoiner("|");
        for (String field : FIELDS) {
            String value = single(params.get(field));
            if (value == null) {
                return false;
            }
            canonical.add(value);
        }
        String signature = single(params.get("signature"));
        String ts = single(params.get("timestamp"));
        if (signature == null || signature.isEmpty() || ts == null) {
            return false;
        }
        long timestamp;
        try {
            timestamp = Long.parseLong(ts);
        } catch (NumberFormatException e) {
            return false;
        }
        if (timestamp <= 0 || Math.abs(System.currentTimeMillis() / 1000L - timestamp) > toleranceSeconds) {
            return false;
        }
        byte[] expected = Webhooks.hmacSha256Hex(secret, canonical.toString()).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.UTF_8));
    }

    public static boolean verify(Map<String, ?> params, String secret) {
        return verify(params, secret, DEFAULT_TOLERANCE_SECONDS);
    }

    /** "" for a missing value, the value for one, null (reject) for a repeated or odd value. */
    private static String single(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof String) {
            return (String) value;
        }
        if (value instanceof String[]) {
            String[] values = (String[]) value;
            return values.length == 0 ? "" : values.length == 1 ? values[0] : null;
        }
        return null;
    }
}

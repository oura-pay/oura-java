package com.ourapayment;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Webhook signature verification. Dependency-free (no JSON library) so the
 * security-critical path stays small and auditable.
 */
public final class Webhooks {
    public static final long DEFAULT_TOLERANCE_SECONDS = 300;

    private Webhooks() {
    }

    /**
     * Returns true only if the signature is valid AND fresh. Uses
     * MessageDigest.isEqual (constant time) and rejects timestamps outside the
     * tolerance window. Fails closed. {@code payload} must be the raw request body.
     */
    public static boolean verify(String payload, String signatureHeader, String secret, long toleranceSeconds) {
        if (isBlank(payload) || isBlank(signatureHeader) || isBlank(secret)) {
            return false;
        }

        // t=<unix>,v1=<hex>[,v1=<hex>...]: one v1 per secret while a secret is being rotated.
        String timestampStr = null;
        List<String> presented = new ArrayList<>();
        for (String segment : signatureHeader.split(",")) {
            int eq = segment.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = segment.substring(0, eq).trim();
            String value = segment.substring(eq + 1).trim();
            if (key.equals("t")) {
                timestampStr = value;
            } else if (key.equals("v1") && !value.isEmpty()) {
                presented.add(value);
            }
        }

        if (timestampStr == null || presented.isEmpty()) {
            return false;
        }

        long timestamp;
        try {
            timestamp = Long.parseLong(timestampStr);
        } catch (NumberFormatException e) {
            return false;
        }
        if (timestamp == 0) {
            return false;
        }

        long now = System.currentTimeMillis() / 1000L;
        if (Math.abs(now - timestamp) > toleranceSeconds) {
            return false;
        }

        byte[] expected = hmacSha256Hex(secret, timestamp + "." + payload).getBytes(StandardCharsets.UTF_8);
        for (String signature : presented) {
            if (MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.UTF_8))) {
                return true;
            }
        }
        return false;
    }

    public static boolean verify(String payload, String signatureHeader, String secret) {
        return verify(payload, signatureHeader, secret, DEFAULT_TOLERANCE_SECONDS);
    }

    /**
     * Verify a webhook and return the raw, trusted payload string (parse it with
     * your JSON library of choice). Throws OuraException if verification fails.
     */
    public static String constructEvent(String payload, String signatureHeader, String secret, long toleranceSeconds) {
        if (!verify(payload, signatureHeader, secret, toleranceSeconds)) {
            throw new OuraException("INVALID_SIGNATURE", "Webhook signature verification failed", 400);
        }
        return payload;
    }

    public static String constructEvent(String payload, String signatureHeader, String secret) {
        return constructEvent(payload, signatureHeader, secret, DEFAULT_TOLERANCE_SECONDS);
    }

    static String hmacSha256Hex(String secret, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(raw.length * 2);
            for (byte b : raw) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new OuraException("INTERNAL", "HMAC computation failed", 0);
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isEmpty();
    }
}

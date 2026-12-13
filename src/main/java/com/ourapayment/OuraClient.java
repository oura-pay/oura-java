package com.ourapayment;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.ToNumberPolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/** Server-side OuraPayment client. It holds your secret key: never use it in a browser or app. */
public class OuraClient {
    private static final String DEFAULT_BASE_URL = "https://api.ourapayment.com";
    private static final String VERSION = "0.1.0";

    private final String apiKey;
    private final String baseUrl;
    private final int maxRetries;
    private final Duration timeout;
    private final HttpClient http;
    // Whole numbers (amounts in paisa) come back as Long, not Double.
    private final Gson gson = new GsonBuilder().setObjectToNumberStrategy(ToNumberPolicy.LONG_OR_DOUBLE).create();
    public final Payments payments;
    public final Refunds refunds;

    /** Tests set this to 0 so retries don't wait. */
    static long backoffUnitMillis = 1000L;

    public OuraClient(String apiKey) {
        this(apiKey, DEFAULT_BASE_URL, Duration.ofSeconds(30), 2);
    }

    public OuraClient(String apiKey, String baseUrl, Duration timeout, int maxRetries) {
        if (apiKey == null || apiKey.isEmpty()) {
            throw new OuraException("VALIDATION_ERROR", "An API key (sk_test_... or sk_live_...) is required", 0);
        }
        String base = (baseUrl == null ? DEFAULT_BASE_URL : baseUrl).replaceAll("/$", "");
        if (!base.startsWith("https://")
                && !base.startsWith("http://localhost")
                && !base.startsWith("http://127.0.0.1")) {
            throw new OuraException("VALIDATION_ERROR", "baseUrl must use https (localhost may use http)", 0);
        }
        this.apiKey = apiKey;
        this.baseUrl = base;
        this.maxRetries = maxRetries;
        this.timeout = timeout;
        // HttpClient verifies TLS certificates by default; we never disable it.
        this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
        this.payments = new Payments(this);
        this.refunds = new Refunds(this);
    }

    @SuppressWarnings("unchecked")
    Map<String, Object> request(String method, String path, String query, Object body, String idempotencyKey) {
        String url = baseUrl + path + (query == null || query.isEmpty() ? "" : "?" + query);

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .header("Authorization", "Bearer " + apiKey)
                .header("Accept", "application/json")
                .header("User-Agent", "ourapayment-java/" + VERSION)
                .timeout(timeout);

        String payload = body == null ? null : gson.toJson(body);
        if (payload != null) {
            builder.header("Content-Type", "application/json");
        }
        if (idempotencyKey != null) {
            builder.header("Idempotency-Key", idempotencyKey);
        }
        builder.method(method, payload == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8));

        HttpRequest httpRequest = builder.build();

        // Retrying is safe only when the server can tell a retry from a new request.
        boolean retryable = method.equals("GET") || idempotencyKey != null;
        OuraException lastErr = null;
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                HttpResponse<String> response = http.send(httpRequest, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                String text = response.body();

                if (status >= 200 && status < 300) {
                    return text == null || text.isEmpty()
                            ? Map.of()
                            : gson.fromJson(text, Map.class);
                }

                OuraException err = toError(status, text,
                        response.headers().firstValue("x-request-id").orElse(null));
                if (retryable && (status == 429 || status >= 500) && attempt < maxRetries) {
                    lastErr = err;
                    sleep(backoffMillis(attempt));
                    continue;
                }
                throw err;
            } catch (OuraException e) {
                throw e;
            } catch (Exception e) {
                lastErr = new OuraException("CONNECTION_ERROR", String.valueOf(e.getMessage()), 0);
                if (retryable && attempt < maxRetries) {
                    sleep(backoffMillis(attempt));
                    continue;
                }
                throw lastErr;
            }
        }
        throw lastErr != null ? lastErr : new OuraException("CONNECTION_ERROR", "Request failed", 0);
    }

    static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    static String newIdempotencyKey() {
        return UUID.randomUUID().toString();
    }

    private OuraException toError(int status, String text, String requestId) {
        try {
            JsonObject root = gson.fromJson(text, JsonObject.class);
            JsonObject error = root != null && root.has("error") ? root.getAsJsonObject("error") : null;
            if (error != null) {
                String code = error.has("code") ? error.get("code").getAsString() : "INTERNAL";
                String message = error.has("message") ? error.get("message").getAsString() : "HTTP " + status;
                Object details = error.has("details") ? gson.fromJson(error.get("details"), Object.class) : null;
                return new OuraException(code, message, status, details, requestId);
            }
        } catch (RuntimeException ignored) {
            // fall through
        }
        return new OuraException("INTERNAL", "HTTP " + status, status, null, requestId);
    }

    private static long backoffMillis(int attempt) {
        return Math.min(backoffUnitMillis * (1L << attempt), 4 * backoffUnitMillis);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

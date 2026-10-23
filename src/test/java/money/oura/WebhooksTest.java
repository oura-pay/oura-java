package money.oura;

import java.nio.charset.StandardCharsets;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Dependency-free test runner for the webhook verifier (the security-critical
 * path). Run: javac the two non-Gson classes + this, then `java money.oura.WebhooksTest`.
 * A JUnit version of these same cases is what CI runs via Maven/Gradle.
 */
public class WebhooksTest {
    private static final String SECRET = "whsec_test_secret_key_123456789";
    private static int failures = 0;

    public static void main(String[] args) {
        long now = System.currentTimeMillis() / 1000L;

        check("accepts valid fresh", Webhooks.verify("{\"id\":\"evt_1\"}", sign("{\"id\":\"evt_1\"}", now), SECRET));
        check("rejects tampered", !Webhooks.verify("{\"id\":\"evt_1\"} ", sign("{\"id\":\"evt_1\"}", now), SECRET));
        check("rejects wrong secret", !Webhooks.verify("{}", sign("{}", now), "wrong"));
        check("rejects expired", !Webhooks.verify("{}", sign("{}", now - 600), SECRET));
        check("rejects malformed", !Webhooks.verify("{}", "garbage", SECRET));
        check("rejects empty header", !Webhooks.verify("{}", "", SECRET));

        String payload = "{\"id\":\"evt_9\"}";
        check("constructEvent returns verified payload",
                Webhooks.constructEvent(payload, sign(payload, now), SECRET).equals(payload));

        boolean threw = false;
        try {
            Webhooks.constructEvent("{}", "t=1,v1=deadbeef", SECRET);
        } catch (OuraException e) {
            threw = true;
        }
        check("constructEvent throws on bad sig", threw);

        if (failures > 0) {
            System.out.println("\n" + failures + " test(s) failed");
            System.exit(1);
        }
        System.out.println("\nAll tests passed");
    }

    private static String sign(String payload, long ts) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal((ts + "." + payload).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : raw) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return "t=" + ts + ",v1=" + sb;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static void check(String name, boolean cond) {
        if (cond) {
            System.out.println("  ok   " + name);
        } else {
            System.out.println("  FAIL " + name);
            failures++;
        }
    }
}

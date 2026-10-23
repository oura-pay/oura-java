# oura-java

Official Oura payment gateway SDK for Java (11+). Server-side — holds your secret
key. JSON via [Gson](https://github.com/google/gson); webhook verification is
dependency-free.

```xml
<dependency>
  <groupId>money.oura</groupId>
  <artifactId>oura-java</artifactId>
  <version>0.1.0</version>
</dependency>
```

## Accept a payment

```java
import money.oura.OuraClient;
import money.oura.Payments;
import java.util.List;
import java.util.Map;

OuraClient oura = new OuraClient(System.getenv("OURA_SECRET_KEY"));

Map<String, Object> params = Payments.params();
params.put("amount", 1000);                       // paisa -> NPR 10.00
params.put("methods", List.of("esewa", "khalti"));
params.put("return_url", "https://shop.example.com/return");

Map<String, Object> payment = oura.payments.create(params);
String checkoutUrl = (String) payment.get("checkout_url"); // hosted checkout
```

A UUID `Idempotency-Key` is generated automatically; pass your own:

```java
oura.payments.create(params, "order_" + orderId);
```

Other calls: `oura.payments.retrieve(id)`, `oura.payments.list(20, null)`,
`oura.payments.cancel(id)`, `oura.balance()`.

## Verify webhooks

```java
import money.oura.Webhooks;
import money.oura.OuraException;

try {
    String payload = Webhooks.constructEvent(rawBody, signatureHeader, webhookSecret);
    // payload is the trusted raw JSON — parse with Gson:
    JsonObject event = new Gson().fromJson(payload, JsonObject.class);
} catch (OuraException e) {
    // 400 — bad signature
}
```

`Webhooks.verify(raw, header, secret, 300)` returns a boolean. Both use
`MessageDigest.isEqual` (constant time) and reject stale timestamps.

## Errors

`OuraException` exposes `getCode()`, `getStatus()`, and `getMessage()`.

## Test

```bash
mvn test     # or: gradle test
# Security core only, no deps:
javac -d out src/main/java/money/oura/OuraException.java \
             src/main/java/money/oura/Webhooks.java \
             src/test/java/money/oura/WebhooksTest.java
java -cp out money.oura.WebhooksTest
```

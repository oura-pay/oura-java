# ourapayment-java

Java SDK for [OuraPayment](https://ourapayment.com): take eSewa, Khalti and Fonepay payments in Nepal with
one integration. Server-side only: it holds your secret key. Java 11 or later; one dependency (Gson).

Maven:

```xml
<dependency>
  <groupId>com.ourapayment</groupId>
  <artifactId>ourapayment-java</artifactId>
  <version>0.1.0</version>
</dependency>
```

Gradle:

```groovy
implementation 'com.ourapayment:ourapayment-java:0.1.0'
```

## Take a payment

```java
import com.ourapayment.OuraClient;
import com.ourapayment.Payments;

OuraClient oura = new OuraClient(System.getenv("OURA_SECRET_KEY")); // sk_test_... or sk_live_...

Map<String, Object> params = Payments.params();
params.put("amount", 125050); // paisa: NPR 1,250.50
params.put("methods", List.of("esewa", "khalti", "fonepay"));
params.put("reference", "order_1234");
params.put("return_url", "https://shop.example.com/oura/return");

// The second argument is the Idempotency-Key: null generates one; your order ID makes a retry
// return the same payment.
Map<String, Object> payment = oura.payments.create(params, "order_1234");
response.sendRedirect((String) payment.get("checkout_url"));
```

Checkout shows only the methods your account can take right now. Through `khalti` the customer can also pay
with connectIPS, mobile banking or a card. Responses are `Map<String, Object>`; whole numbers such as
`amount` are `Long`.

Other calls:

```java
oura.payments.retrieve("pay_...");
oura.payments.list(20, "pay_...");  // {"data": [...], "has_more": bool}
oura.payments.cancel("pay_...");    // only while not paid

oura.refunds.create("pay_...", 5000, "damaged item", null);
oura.refunds.list("pay_...");       // {"data": [...]}
```

## Confirm the payment with the webhook

The webhook is the reliable confirmation: it arrives even if the customer closes the browser. Verify it
against the **raw** request body; `constructEvent` returns the verified JSON for your JSON library.

```java
import com.ourapayment.OuraException;
import com.ourapayment.Webhooks;

String raw = new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
try {
    String json = Webhooks.constructEvent(raw, request.getHeader("X-Oura-Signature"), System.getenv("OURA_WEBHOOK_SECRET"));
    // Parse json. On "payment.succeeded", mark the order data.reference as paid, once, and check data.amount.
    response.setStatus(200);
} catch (OuraException e) {
    response.setStatus(400);
}
```

Event types: `payment.succeeded`, `payment.failed`, `payment.expired`, `payment.cancelled`, and for refunds
`refund.succeeded`, `refund.failed` and `refund.manual_required` (eSewa and Fonepay: finish it in their portal).

## Check the return URL

When the customer comes back, OuraPayment adds signed parameters to your `return_url`. Check them before you
show "paid", and find the order by `payment_id` or `reference`, never by a parameter you added yourself.

```java
import com.ourapayment.Returns;

if (!Returns.verify(request.getParameterMap(), System.getenv("OURA_WEBHOOK_SECRET"))) {
    response.sendError(400, "Invalid return");
    return;
}
// request.getParameter("status") is now trustworthy for display. The webhook still marks the order paid.
```

## Errors

Every failed call throws `OuraException` (unchecked) with `getCode()` (for example `VALIDATION_ERROR`,
`UNAUTHORIZED`, `CONFLICT`, `RATE_LIMITED`), `getStatus()`, `getMessage()`, `getDetails()` and
`getRequestId()`. Reads and calls with an Idempotency-Key are retried twice on network errors, 429 and 5xx.

```java
new OuraClient(key, "https://api.ourapayment.com", Duration.ofSeconds(30), 2);
```

## Development

```bash
mvn test
```

## Links

* Docs: <https://docs.ourapayment.com/sdks/java/>
* API reference: <https://docs.ourapayment.com/api/>
* Report a security issue: security@ourapayment.com

MIT licensed. Contributions are welcome.

package com.evshare.payment;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Razorpay Orders, Payments, Refunds and webhooks (https://razorpay.com/docs/api). The only class
 * that knows its API. With {@code rzp_test_} keys everything runs in Razorpay's sandbox.
 *
 * <p>Amounts travel as whole paise. Responses and events also carry card, UPI and contact data;
 * only the fields read below leave this class and nothing else is stored or logged.
 */
class RazorpayGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(RazorpayGateway.class);
    /** Ids become part of a URL, and a payment id comes from the client. */
    private static final Pattern ID = Pattern.compile("(order|pay|rfnd)_[A-Za-z0-9]{1,50}");
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final String keyId;
    private final byte[] keySecret;
    private final byte[] webhookSecret;
    private final String baseUrl;
    private final String authorization;
    private final JsonMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    RazorpayGateway(PaymentProperties properties, JsonMapper json) {
        this.keyId = properties.keyId();
        this.keySecret = properties.keySecret().getBytes(StandardCharsets.UTF_8);
        this.webhookSecret = properties.webhookSecret().getBytes(StandardCharsets.UTF_8);
        this.baseUrl = properties.apiBaseUrl() + "/v1";
        this.authorization = "Basic " + Base64.getEncoder().encodeToString(
                (keyId + ":" + properties.keySecret()).getBytes(StandardCharsets.UTF_8));
        this.json = json;
    }

    @Override
    public String provider() {
        return "RAZORPAY";
    }

    /**
     * Razorpay has no idempotency for orders. That is safe: an order can only be paid through the
     * checkout, and only the one order stored for the booking is ever sent to a browser.
     */
    @Override
    public String createOrder(String bookingReference, BigDecimal amount, String currency, String idempotencyKey) {
        JsonNode order = call("POST", "/orders", Map.of("amount", paise(amount), "currency", currency,
                "receipt", idempotencyKey, "notes", Map.of("bookingReference", bookingReference)), null).require();
        String id = text(order, "id");
        if (id == null || !ID.matcher(id).matches() || order.path("amount").asLong() != paise(amount)
                || !currency.equals(text(order, "currency"))) {
            log.error("Razorpay returned an order that does not match the request for {}", bookingReference);
            throw new ApiException(ErrorCode.PROVIDER_ERROR);
        }
        return id;
    }

    @Override
    public Map<String, String> checkout(String orderId) {
        return Map.of("keyId", keyId);
    }

    /** The signature proves that the result is genuine; the payment is then read from Razorpay itself. */
    @Override
    public VerifiedPayment verify(PaymentProof proof) {
        String expected = Signatures.hmacSha256(keySecret,
                (proof.orderId() + "|" + proof.paymentId()).getBytes(StandardCharsets.UTF_8));
        if (!Signatures.same(expected, proof.signature()) || !ID.matcher(proof.paymentId()).matches()) {
            throw new ApiException(ErrorCode.PAYMENT_VERIFICATION_FAILED);
        }
        JsonNode payment = capture(call("GET", "/payments/" + proof.paymentId(), null, null).require());
        if (!proof.orderId().equals(text(payment, "order_id")) || !"captured".equals(text(payment, "status"))) {
            throw new ApiException(ErrorCode.PAYMENT_VERIFICATION_FAILED);
        }
        return verified(payment, VerificationSource.CLIENT_SIGNATURE);
    }

    /**
     * Takes the money of a payment that is only authorised (account set to manual capture, or a late
     * authorisation). If Razorpay captured it at the same moment this call fails and the payment is
     * read again.
     */
    private JsonNode capture(JsonNode payment) {
        if (!"authorized".equals(text(payment, "status"))) {
            return payment;
        }
        String path = "/payments/" + id(text(payment, "id"));
        Reply reply = call("POST", path + "/capture", Map.of("amount", payment.path("amount").asLong(),
                "currency", payment.path("currency").asString("")), null);
        return reply.status() / 100 == 2 ? reply.body() : call("GET", path, null, null).require();
    }

    @Override
    public RefundResult refund(String providerPaymentId, BigDecimal amount, String currency, String idempotencyKey) {
        Reply reply = call("POST", "/payments/" + id(providerPaymentId) + "/refund", Map.of("amount", paise(amount),
                "speed", "normal", "receipt", idempotencyKey), idempotencyKey);
        if (reply.status() == 400) {
            // Razorpay refused and created no refund (e.g. balance too low); an admin decides what next.
            return new RefundResult(null, RefundStatus.FAILED, Signatures.cut(reply.error(), 500));
        }
        return refundResult(reply.require());
    }

    @Override
    public RefundResult fetchRefund(String providerRefundId) {
        return refundResult(call("GET", "/refunds/" + id(providerRefundId), null, null).require());
    }

    private static RefundResult refundResult(JsonNode refund) {
        String id = text(refund, "id");
        return switch (refund.path("status").asString("")) {
            case "processed" -> new RefundResult(id, RefundStatus.SUCCEEDED, null);
            case "failed" -> new RefundResult(id, RefundStatus.FAILED, "Razorpay could not complete the refund");
            case "pending" -> new RefundResult(id, RefundStatus.PROCESSING, null);
            default -> throw new ApiException(ErrorCode.PROVIDER_ERROR);
        };
    }

    @Override
    public OrderState fetchOrder(String orderId) {
        VerifiedPayment captured = null;
        JsonNode failure = null;
        for (JsonNode p : call("GET", "/orders/" + id(orderId) + "/payments", null, null).require().path("items")) {
            JsonNode payment = capture(p);
            if (!orderId.equals(text(payment, "order_id"))) {
                continue;
            }
            if ("captured".equals(text(payment, "status")) && captured == null) {
                captured = verified(payment, VerificationSource.API_FETCH);
            } else if ("failed".equals(text(payment, "status")) && (failure == null
                    || payment.path("created_at").asLong() > failure.path("created_at").asLong())) {
                failure = payment;
            }
        }
        return new OrderState(captured, captured != null || failure == null ? null : failed(failure));
    }

    @Override
    public Optional<PaymentTotals> fetchTotals(String providerPaymentId) {
        JsonNode p = call("GET", "/payments/" + id(providerPaymentId), null, null).require();
        boolean captured = "captured".equals(text(p, "status")) || "refunded".equals(text(p, "status"));
        return Optional.of(new PaymentTotals(captured ? rupees(p.path("amount").asLong()) : BigDecimal.ZERO,
                rupees(p.path("amount_refunded").asLong()), text(p, "currency")));
    }

    @Override
    public Optional<WebhookEvent> webhook(byte[] body, UnaryOperator<String> header) {
        if (!Signatures.same(Signatures.hmacSha256(webhookSecret, body), header.apply("X-Razorpay-Signature"))) {
            return Optional.empty();
        }
        JsonNode event = json.readTree(body);
        String type = event.path("event").asString("unknown");
        String id = header.apply("X-Razorpay-Event-Id");
        if (id == null || id.isBlank() || id.length() > 100) {
            id = "sha256:" + Signatures.sha256(body);
        }
        JsonNode payment = event.path("payload").path("payment").path("entity");
        JsonNode refund = event.path("payload").path("refund").path("entity");
        return Optional.of(switch (type) {
            case "payment.captured", "order.paid" -> new WebhookEvent(id, type,
                    "captured".equals(text(payment, "status")) && text(payment, "order_id") != null
                            ? verified(payment, VerificationSource.WEBHOOK) : null, null, null);
            case "payment.failed" -> new WebhookEvent(id, type, null,
                    text(payment, "order_id") == null ? null : failed(payment), null);
            case "refund.processed", "refund.failed" -> new WebhookEvent(id, type, null, null,
                    new RefundUpdate(text(refund, "payment_id"), text(refund, "receipt"),
                            rupees(refund.path("amount").asLong()), text(refund, "currency"), refundResult(refund)));
            default -> new WebhookEvent(id, type, null, null, null);
        });
    }

    private static VerifiedPayment verified(JsonNode p, VerificationSource source) {
        return new VerifiedPayment(text(p, "order_id"), text(p, "id"), rupees(p.path("amount").asLong()),
                text(p, "currency"), Signatures.cut(text(p, "method"), 32), source);
    }

    private static FailedPayment failed(JsonNode p) {
        String reason = text(p, "error_reason");
        return new FailedPayment(text(p, "order_id"), text(p, "id"), reason != null ? reason : text(p, "error_code"),
                text(p, "error_description"));
    }

    // ------------------------------------------------------------ HTTP

    private record Reply(int status, JsonNode body) {

        /** The body of a success; anything else is the provider's failure. */
        JsonNode require() {
            if (status / 100 != 2) {
                throw new ApiException(ErrorCode.PROVIDER_ERROR);
            }
            return body;
        }

        String error() {
            return body.path("error").path("description").asString("Refused by Razorpay");
        }
    }

    private Reply call(String method, String path, Object body, String refundIdempotencyKey) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(TIMEOUT)
                .header("Authorization", authorization).header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        if (refundIdempotencyKey != null) {
            request.header("X-Refund-Idempotency", refundIdempotencyKey);
        }
        try {
            HttpResponse<byte[]> response = http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
            Reply reply = new Reply(response.statusCode(), json.readTree(response.body()));
            if (response.statusCode() / 100 != 2) {
                log.warn("Razorpay {} {} answered {}: {}", method, path, response.statusCode(), reply.error());
            }
            return reply;
        } catch (IOException | JacksonException e) {
            log.warn("Razorpay {} {} failed: {}", method, path, e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.PROVIDER_ERROR);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(ErrorCode.PROVIDER_ERROR);
        }
    }

    private static String id(String id) {
        if (id == null || !ID.matcher(id).matches()) {
            throw new ApiException(ErrorCode.PROVIDER_ERROR);
        }
        return id;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isString() ? value.asString() : null;
    }

    private static long paise(BigDecimal amount) {
        return amount.movePointRight(2).longValueExact();
    }

    private static BigDecimal rupees(long paise) {
        return BigDecimal.valueOf(paise, 2).setScale(2, RoundingMode.UNNECESSARY);
    }
}

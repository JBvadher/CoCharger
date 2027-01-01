package com.evshare.booking;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The parts of Razorpay's API that EVShare uses, over real HTTP, with Razorpay's field names and signatures. */
class RazorpayStub {

    static final String KEY_ID = "rzp_test_stub";
    static final String KEY_SECRET = "stub-key-secret";
    static final String WEBHOOK_SECRET = "stub-webhook-secret";

    private static final AtomicInteger IDS = new AtomicInteger();

    final JsonMapper json = JsonMapper.builder().build();
    final Map<String, Map<String, Object>> orders = new ConcurrentHashMap<>();
    final Map<String, Map<String, Object>> payments = new ConcurrentHashMap<>();
    final Map<String, Map<String, Object>> refunds = new ConcurrentHashMap<>();
    private final Map<String, String> refundKeys = new ConcurrentHashMap<>();
    private final HttpServer server;

    /** Answer to new refunds: processed, pending or failed; "reject" = 400, "down" = 500 for everything. */
    volatile String mode = "processed";

    RazorpayStub() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/v1", this::handle);
        server.start();
    }

    String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    private void handle(HttpExchange x) throws IOException {
        String basic = "Basic " + Base64.getEncoder().encodeToString((KEY_ID + ":" + KEY_SECRET).getBytes());
        String[] path = x.getRequestURI().getPath().split("/"); // "", v1, orders, id, payments
        byte[] raw = x.getRequestBody().readAllBytes();
        JsonNode body = raw.length == 0 ? null : json.readTree(raw);
        if (!basic.equals(x.getRequestHeaders().getFirst("Authorization"))) {
            reply(x, 401, error("Authentication failed"));
        } else if (mode.equals("down")) {
            reply(x, 500, error("Server error"));
        } else if (path[2].equals("orders") && path.length == 3) {
            Map<String, Object> order = new LinkedHashMap<>(Map.of("id", id("order"), "entity", "order", "amount",
                    body.get("amount").asLong(), "currency", body.get("currency").asString(), "receipt",
                    body.get("receipt").asString(), "status", "created"));
            orders.put((String) order.get("id"), order);
            reply(x, 200, order);
        } else if (path[2].equals("orders")) {
            List<?> items = payments.values().stream().filter(p -> path[3].equals(p.get("order_id"))).toList();
            reply(x, 200, Map.of("entity", "collection", "count", items.size(), "items", items));
        } else if (path[2].equals("payments") && path.length == 4) {
            reply(x, payments.containsKey(path[3]) ? 200 : 400, payments.getOrDefault(path[3], error("No such id")));
        } else if (path[2].equals("payments") && path[4].equals("capture")) {
            payments.get(path[3]).put("status", "captured");
            reply(x, 200, payments.get(path[3]));
        } else if (path[2].equals("payments")) {
            refund(x, path[3], body);
        } else {
            reply(x, 200, refunds.get(path[3]));
        }
    }

    private void refund(HttpExchange x, String paymentId, JsonNode body) throws IOException {
        if (mode.equals("reject")) {
            reply(x, 400, error("Your account does not have enough balance to carry out the refund operation."));
            return;
        }
        String id = refundKeys.computeIfAbsent(x.getRequestHeaders().getFirst("X-Refund-Idempotency"), k -> {
            Map<String, Object> refund = new LinkedHashMap<>(Map.of("id", id("rfnd"), "entity", "refund", "amount",
                    body.get("amount").asLong(), "currency", "INR", "payment_id", paymentId, "receipt",
                    body.get("receipt").asString(), "status", mode));
            refunds.put((String) refund.get("id"), refund);
            if (!mode.equals("failed")) {
                payments.get(paymentId).merge("amount_refunded", body.get("amount").asLong(),
                        (a, b) -> (Long) a + (Long) b);
            }
            return (String) refund.get("id");
        });
        reply(x, 200, refunds.get(id));
    }

    /** A customer pays (or fails to pay) an order; returns Razorpay's payment id. */
    String pay(String orderId, String status, long paise) {
        Map<String, Object> p = new LinkedHashMap<>(Map.of("id", id("pay"), "entity", "payment", "amount", paise,
                "currency", "INR", "status", status, "order_id", orderId, "method", "card", "amount_refunded", 0L));
        // What Razorpay really sends along and EVShare must not keep.
        p.put("card", Map.of("last4", "1111", "network", "Visa", "name", "Asha Cardholder"));
        p.put("email", "asha.card@example.com");
        p.put("contact", "+919999999999");
        if (status.equals("failed")) {
            p.put("error_code", "BAD_REQUEST_ERROR");
            p.put("error_description", "Payment was declined by the bank");
            p.put("error_reason", "payment_failed");
        }
        payments.put((String) p.get("id"), p);
        return (String) p.get("id");
    }

    String checkoutSignature(String orderId, String paymentId) {
        return hmac(KEY_SECRET, orderId + "|" + paymentId);
    }

    String paymentEvent(String type, String paymentId) {
        return event(type, Map.of("payment", Map.of("entity", payments.get(paymentId))));
    }

    String refundEvent(String type, String refundId, String status) {
        Map<String, Object> refund = refunds.get(refundId);
        refund.put("status", status);
        return event(type, Map.of("refund", Map.of("entity", refund), "payment", Map.of("entity",
                payments.get((String) refund.get("payment_id")))));
    }

    private String event(String type, Map<String, Object> payload) {
        return json.writeValueAsString(Map.of("entity", "event", "event", type, "contains", payload.keySet(), "payload",
                payload, "created_at", 1798800000));
    }

    static String hmac(String secret, String text) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static String id(String prefix) {
        return prefix + "_Stub%08d".formatted(IDS.incrementAndGet());
    }

    private static Map<String, Object> error(String description) {
        return Map.of("error", Map.of("code", "BAD_REQUEST_ERROR", "description", description));
    }

    private void reply(HttpExchange x, int status, Object body) throws IOException {
        byte[] bytes = json.writeValueAsBytes(body);
        x.sendResponseHeaders(status, bytes.length);
        x.getResponseBody().write(bytes);
        x.close();
    }
}

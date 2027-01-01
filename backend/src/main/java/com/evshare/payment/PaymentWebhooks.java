package com.evshare.payment;

import com.evshare.common.config.UtcTime;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.payment.PaymentGateway.WebhookEvent;
import java.time.Clock;
import java.util.function.UnaryOperator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Signed provider events (BR-PAY-06). An event is stored before it is handled and marked afterwards,
 * so a finished event is never handled again and one that failed is handled when the provider
 * repeats it. Two copies arriving together are harmless: the handler locks the booking and changes
 * nothing the second time.
 */
@Service
class PaymentWebhooks {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhooks.class);

    private final PaymentGateway gateway;
    private final PaymentEventHandler handler;
    private final ReconciliationIssues issues;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    PaymentWebhooks(PaymentGateway gateway, PaymentEventHandler handler, ReconciliationIssues issues,
                    JdbcTemplate jdbc, Clock clock) {
        this.gateway = gateway;
        this.handler = handler;
        this.issues = issues;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    void receive(String provider, byte[] body, UnaryOperator<String> header) {
        if (!gateway.provider().equalsIgnoreCase(provider)) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        WebhookEvent event = gateway.webhook(body, header).orElseThrow(() -> {
            log.warn("Rejected a {} webhook without a valid signature", provider);
            return new ApiException(ErrorCode.WEBHOOK_REJECTED);
        });
        if (!store(event, body)) {
            return;
        }
        try {
            finish(event, handle(event) ? "PROCESSED" : "IGNORED", null);
        } catch (RuntimeException e) {
            finish(event, "FAILED", e.getClass().getSimpleName()
                    + (e instanceof ApiException api ? " " + api.code() : ""));
            throw e; // not a 2xx, so the provider sends the event again
        }
    }

    /** @return false if the event was finished before */
    private boolean store(WebhookEvent e, byte[] body) {
        String orderId = e.captured() != null ? e.captured().orderId() : e.failed() != null ? e.failed().orderId() : null;
        String paymentId = e.captured() != null ? e.captured().paymentId()
                : e.failed() != null ? e.failed().paymentId() : e.refund() != null ? e.refund().paymentId() : null;
        try {
            jdbc.update("INSERT INTO payment_webhook_events (provider, event_id, event_type, payload_sha256,"
                    + " provider_order_id, provider_payment_id, provider_refund_id) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    gateway.provider(), e.eventId(), Signatures.cut(e.type(), 64), Signatures.sha256(body), orderId,
                    paymentId, e.refund() == null ? null : e.refund().result().providerRefundId());
            return true;
        } catch (DuplicateKeyException duplicate) {
            jdbc.update("UPDATE payment_webhook_events SET attempts = attempts + 1 WHERE provider = ? AND event_id = ?",
                    gateway.provider(), e.eventId());
            String status = jdbc.queryForObject("SELECT status FROM payment_webhook_events WHERE provider = ?"
                    + " AND event_id = ?", String.class, gateway.provider(), e.eventId());
            return !"PROCESSED".equals(status) && !"IGNORED".equals(status);
        }
    }

    private boolean handle(WebhookEvent e) {
        if (e.captured() != null) {
            return handler.captured(e.captured());
        }
        if (e.failed() != null) {
            return handler.failed(e.failed());
        }
        if (e.refund() != null && !handler.refundUpdated(e.refund())) {
            reportUnknownRefund(e.refund());
            return false;
        }
        return e.refund() != null;
    }

    /** Only for payments of ours: the provider account may also serve another environment. */
    private void reportUnknownRefund(PaymentGateway.RefundUpdate refund) {
        jdbc.query("SELECT id FROM payments WHERE provider = ? AND provider_payment_id = ?", rs -> {
            issues.report(ReconciliationIssues.Type.UNKNOWN_REFUND, "payment:" + rs.getLong(1),
                    "Refund " + refund.result().providerRefundId() + " of " + refund.amount().toPlainString() + " "
                            + refund.currency() + " was made outside EVShare");
        }, gateway.provider(), refund.paymentId());
    }

    private void finish(WebhookEvent e, String status, String error) {
        jdbc.update("UPDATE payment_webhook_events SET status = ?, error = ?, processed_at = ? WHERE provider = ?"
                + " AND event_id = ? AND status NOT IN ('PROCESSED', 'IGNORED')", status, error,
                UtcTime.toColumn(clock.instant()), gateway.provider(), e.eventId());
    }
}

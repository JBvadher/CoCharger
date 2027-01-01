package com.evshare.payment;

import com.evshare.common.config.UtcTime;
import com.evshare.common.error.ApiException;
import com.evshare.payment.PaymentGateway.OrderState;
import com.evshare.payment.PaymentGateway.PaymentTotals;
import com.evshare.payment.PaymentGateway.RefundUpdate;
import com.evshare.payment.ReconciliationIssues.Type;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Compares EVShare's money records with the provider and with each other (docs/architecture.md
 * §8.3). Lost webhooks are made good here; anything that cannot be explained becomes an issue for
 * an admin and is never corrected silently. Every run is safe to repeat.
 */
@Service
class PaymentReconciliation {

    private static final Logger log = LoggerFactory.getLogger(PaymentReconciliation.class);
    /** Gives the checkout and the webhook time to report first. */
    private static final Duration SETTLE = Duration.ofMinutes(5);
    /** How long an unpaid order is still asked about; late authorisations arrive within days. */
    private static final Duration ORDER_WINDOW = Duration.ofDays(5);
    private static final int BATCH = 50;

    private final PaymentGateway gateway;
    private final PaymentEventHandler handler;
    private final ReconciliationIssues issues;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    PaymentReconciliation(PaymentGateway gateway, PaymentEventHandler handler, ReconciliationIssues issues,
                          JdbcTemplate jdbc, Clock clock) {
        this.gateway = gateway;
        this.handler = handler;
        this.issues = issues;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 900_000, initialDelay = 60_000)
    void scheduled() {
        run(null);
    }

    /** @param adminId null for the scheduled job */
    long run(Long adminId) {
        Instant started = clock.instant();
        int[] errors = {0};
        int orders = 0;
        int refunds = 0;
        int compared = 0;
        if (!"NONE".equals(gateway.provider())) {
            orders = checkUnpaidOrders(started, errors);
            refunds = checkOpenRefunds(started, errors);
            compared = compareCaptured(started, errors);
        }
        checkRecords();
        Integer open = jdbc.queryForObject("SELECT COUNT(*) FROM reconciliation_issues WHERE status = 'OPEN'",
                Integer.class);
        jdbc.update("INSERT INTO reconciliation_runs (started_at, started_by_user_id, orders_checked, refunds_checked,"
                + " payments_compared, provider_errors, open_issues) VALUES (?, ?, ?, ?, ?, ?, ?)",
                UtcTime.toColumn(started), adminId, orders, refunds, compared, errors[0], open);
        return jdbc.queryForObject("SELECT MAX(id) FROM reconciliation_runs", Long.class);
    }

    // ------------------------------------------------------------ with the provider

    /** Orders without a captured payment: every run in the first hour, then hourly. */
    private int checkUnpaidOrders(Instant now, int[] errors) {
        var rows = jdbc.query("SELECT id, provider_order_id FROM payments WHERE provider = ?"
                + " AND status IN ('CREATED', 'FAILED') AND created_at < ? AND created_at > ?"
                + " AND (created_at > ? OR last_checked_at IS NULL OR last_checked_at < ?)"
                + " ORDER BY last_checked_at, id LIMIT " + BATCH, (rs, n) -> new Row(rs.getLong(1), rs.getString(2), null),
                gateway.provider(), UtcTime.toColumn(now.minus(SETTLE)), UtcTime.toColumn(now.minus(ORDER_WINDOW)),
                UtcTime.toColumn(now.minus(Duration.ofHours(1))), UtcTime.toColumn(now.minus(Duration.ofHours(1))));
        for (Row row : rows) {
            attempt("order " + row.providerId(), errors, () -> {
                OrderState state = gateway.fetchOrder(row.providerId());
                if (state.captured() != null) {
                    log.warn("Payment of order {} was found by reconciliation", row.providerId());
                    handler.captured(state.captured());
                } else if (state.lastFailure() != null) {
                    handler.failed(state.lastFailure());
                }
            });
            jdbc.update("UPDATE payments SET last_checked_at = ? WHERE id = ?", UtcTime.toColumn(now), row.id());
        }
        return rows.size();
    }

    private int checkOpenRefunds(Instant now, int[] errors) {
        var rows = jdbc.query("SELECT r.id, r.provider_refund_id, r.idempotency_key, p.provider_payment_id, r.amount,"
                + " r.currency FROM refunds r JOIN payments p ON p.id = r.payment_id WHERE p.provider = ?"
                + " AND r.status = 'PROCESSING' AND r.provider_refund_id IS NOT NULL AND r.updated_at < ?"
                + " ORDER BY RAND() LIMIT " + BATCH, (rs, n) -> new OpenRefund(rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getBigDecimal(5), rs.getString(6)), gateway.provider(),
                UtcTime.toColumn(now.minus(SETTLE)));
        for (OpenRefund r : rows) {
            attempt("refund " + r.providerId(), errors, () -> handler.refundUpdated(new RefundUpdate(r.paymentId(),
                    r.key(), r.amount(), r.currency(), gateway.fetchRefund(r.providerId()))));
        }
        return rows.size();
    }

    /** Captured payments, once after the capture and again after each refund. */
    private int compareCaptured(Instant now, int[] errors) {
        var rows = jdbc.query("SELECT p.id, p.provider_payment_id, p.captured_amount FROM payments p"
                + " WHERE p.provider = ? AND p.status IN ('SUCCEEDED', 'FLAGGED') AND p.reconciled_at IS NULL"
                + " AND p.captured_amount IS NOT NULL AND p.verified_at < ? AND NOT EXISTS (SELECT 1 FROM refunds r"
                + " WHERE r.payment_id = p.id AND r.status IN ('PENDING', 'PROCESSING')) ORDER BY RAND() LIMIT " + BATCH,
                (rs, n) -> new Row(rs.getLong(1), rs.getString(2), rs.getBigDecimal(3)), gateway.provider(),
                UtcTime.toColumn(now.minus(SETTLE)));
        for (Row row : rows) {
            attempt("payment " + row.providerId(), errors, () -> compare(row, now));
        }
        return rows.size();
    }

    private void compare(Row row, Instant now) {
        Optional<PaymentTotals> theirs = gateway.fetchTotals(row.providerId());
        BigDecimal refunded = refunded(row.id());
        if (theirs.isPresent() && (theirs.get().captured().compareTo(row.amount()) != 0
                || theirs.get().refunded().compareTo(refunded) != 0)) {
            issues.report(Type.PROVIDER_MISMATCH, "payment:" + row.id(), "Provider: captured "
                    + theirs.get().captured().toPlainString() + ", refunded " + theirs.get().refunded().toPlainString()
                    + ". EVShare: captured " + row.amount().toPlainString() + ", refunded " + refunded.toPlainString());
        } else {
            jdbc.update("UPDATE payments SET reconciled_at = ? WHERE id = ?", UtcTime.toColumn(now), row.id());
        }
    }

    private BigDecimal refunded(long paymentId) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM refunds WHERE payment_id = ?"
                + " AND status = 'SUCCEEDED'", BigDecimal.class, paymentId);
    }

    private void attempt(String what, int[] errors, Runnable check) {
        try {
            check.run();
        } catch (RuntimeException e) {
            errors[0]++;
            log.warn("Could not reconcile {}: {}", what, e instanceof ApiException api ? api.code() : e);
        }
    }

    private record Row(long id, String providerId, BigDecimal amount) {
    }

    private record OpenRefund(String providerId, String key, String paymentId, BigDecimal amount, String currency) {
    }

    // ------------------------------------------------------------ EVShare's own records

    /** Each check is one statement, so it sees only whole transactions. */
    private void checkRecords() {
        find(Type.LEDGER_MISMATCH, "payment:", "Captured payment without the same amount in the ledger", """
                SELECT p.id FROM payments p
                  LEFT JOIN ledger_transactions t ON t.payment_id = p.id
                  LEFT JOIN ledger_entries e ON e.transaction_id = t.id AND e.account = 'PROVIDER_CLEARING'
                 WHERE p.status IN ('SUCCEEDED', 'FLAGGED')
                   AND (e.id IS NULL OR e.direction <> 'DEBIT' OR e.amount <> p.captured_amount)""");
        find(Type.LEDGER_MISMATCH, "refund:", "Completed refund without the same amount in the ledger", """
                SELECT r.id FROM refunds r
                  LEFT JOIN ledger_transactions t ON t.refund_id = r.id
                  LEFT JOIN ledger_entries e ON e.transaction_id = t.id AND e.account = 'PROVIDER_CLEARING'
                 WHERE r.status = 'SUCCEEDED' AND (e.id IS NULL OR e.direction <> 'CREDIT' OR e.amount <> r.amount)""");
        find(Type.LEDGER_MISMATCH, "ledger-transaction:", "Debits and credits differ", """
                SELECT t.id FROM ledger_transactions t LEFT JOIN ledger_entries e ON e.transaction_id = t.id
                 GROUP BY t.id HAVING COALESCE(SUM(IF(e.direction = 'DEBIT', e.amount, -e.amount)), 1) <> 0""");
        find(Type.LEDGER_MISMATCH, "payout:", "Payout differs from its earnings or the ledger", """
                SELECT o.id FROM host_payouts o
                 WHERE o.amount <> (SELECT COALESCE(SUM(h.net_amount), 0) FROM host_earnings h WHERE h.payout_id = o.id)
                    OR NOT EXISTS (SELECT 1 FROM ledger_transactions t JOIN ledger_entries e ON e.transaction_id = t.id
                                    WHERE t.payout_id = o.id AND e.account = 'HOST_PAYABLE' AND e.amount = o.amount)""");
        find(Type.LEDGER_MISMATCH, "host:", "Unpaid earnings differ from what the ledger owes the host", """
                SELECT h.id FROM host_profiles h
                 WHERE (SELECT COALESCE(SUM(n.net_amount), 0) FROM host_earnings n
                         WHERE n.host_profile_id = h.id AND n.status <> 'PAID_OUT')
                    <> (SELECT COALESCE(SUM(IF(e.direction = 'CREDIT', e.amount, -e.amount)), 0) FROM ledger_entries e
                         WHERE e.host_profile_id = h.id)""");
        find(Type.BOOKING_NOT_PAID, "booking:", "Confirmed or completed without a captured payment", """
                SELECT b.id FROM bookings b
                 WHERE b.status IN ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED')
                   AND NOT EXISTS (SELECT 1 FROM payments p WHERE p.booking_id = b.id AND p.status = 'SUCCEEDED')""");
    }

    private void find(Type type, String subject, String detail, String sql) {
        for (long id : jdbc.queryForList(sql + " LIMIT 100", Long.class)) {
            issues.report(type, subject + id, detail);
        }
    }
}

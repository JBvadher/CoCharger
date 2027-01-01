package com.evshare.booking;

import com.evshare.common.api.PageResponse;
import com.evshare.common.config.UtcTime;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.payment.PaymentStatus;
import com.evshare.payment.RefundReason;
import com.evshare.payment.RefundStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of payments and refunds. */
@Service
class PaymentHistory {

    private static final String FROM = " FROM payments p JOIN bookings b ON b.id = p.booking_id"
            + " WHERE (:driver IS NULL OR b.driver_user_id = :driver) AND (:id IS NULL OR p.id = :id)"
            + " AND (:status IS NULL OR p.status = :status) AND (:refundStatus IS NULL OR EXISTS"
            + " (SELECT 1 FROM refunds r WHERE r.payment_id = p.id AND r.status = :refundStatus"
            + " AND NOT EXISTS (SELECT 1 FROM refunds n WHERE n.retry_of_refund_id = r.id)))";

    private final NamedParameterJdbcTemplate jdbc;

    PaymentHistory(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @param driverId null for the payments of all drivers (admins) */
    @Transactional(readOnly = true)
    PageResponse<PaymentView> list(Long driverId, PaymentStatus status, RefundStatus refundStatus, int page, int size) {
        Map<String, Object> args = args(driverId, null);
        args.put("status", status == null ? null : status.name());
        args.put("refundStatus", refundStatus == null ? null : refundStatus.name());
        long total = jdbc.queryForObject("SELECT COUNT(*)" + FROM, args, Long.class);
        args.put("limit", size);
        args.put("offset", (long) page * size);
        List<PaymentView> items = jdbc.query("SELECT p.*, b.reference" + FROM
                + " ORDER BY p.id DESC LIMIT :limit OFFSET :offset", args, (rs, n) -> view(rs, null));
        return new PageResponse<>(items, page, size, total, (int) Math.ceilDiv(total, size));
    }

    /** One payment with its ledger entries, for admins. */
    @Transactional(readOnly = true)
    PaymentView get(long paymentId) {
        return jdbc.query("SELECT p.*, b.reference" + FROM, args(null, paymentId), (rs, n) -> view(rs, ledger(paymentId)))
                .stream().findFirst().orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Payment not found."));
    }

    private static Map<String, Object> args(Long driverId, Long paymentId) {
        Map<String, Object> args = new HashMap<>();
        args.put("driver", driverId);
        args.put("id", paymentId);
        args.put("status", null);
        args.put("refundStatus", null);
        return args;
    }

    private PaymentView view(ResultSet rs, List<PaymentView.LedgerLine> ledger) throws SQLException {
        return new PaymentView(rs.getLong("id"), rs.getString("reference"), rs.getBigDecimal("amount"),
                rs.getString("currency"), PaymentStatus.valueOf(rs.getString("status")), rs.getString("provider"),
                rs.getString("provider_order_id"), rs.getString("provider_payment_id"), rs.getString("method"),
                rs.getBigDecimal("captured_amount"), rs.getString("failure_reason"), UtcTime.fromColumn(rs, "created_at"),
                UtcTime.fromColumn(rs, "verified_at"), refunds(rs.getLong("id")), ledger);
    }

    private List<PaymentView.RefundView> refunds(long paymentId) {
        return jdbc.query("SELECT * FROM refunds WHERE payment_id = :id ORDER BY id", Map.of("id", paymentId),
                (rs, n) -> new PaymentView.RefundView(rs.getLong("id"), rs.getBigDecimal("amount"),
                        rs.getBigDecimal("refund_percent"), RefundReason.valueOf(rs.getString("reason_code")),
                        RefundStatus.valueOf(rs.getString("status")), rs.getString("provider_refund_id"),
                        UtcTime.fromColumn(rs, "created_at"), UtcTime.fromColumn(rs, "processed_at"),
                        rs.getString("failure_reason")));
    }

    private List<PaymentView.LedgerLine> ledger(long paymentId) {
        return jdbc.query("SELECT t.transaction_type, e.account, e.direction, e.amount, t.occurred_at"
                + " FROM ledger_transactions t JOIN ledger_entries e ON e.transaction_id = t.id WHERE t.payment_id = :id"
                + " OR t.refund_id IN (SELECT id FROM refunds WHERE payment_id = :id) ORDER BY e.id",
                Map.of("id", paymentId), (rs, n) -> new PaymentView.LedgerLine(rs.getString(1), rs.getString(2),
                        rs.getString(3), rs.getBigDecimal(4), UtcTime.fromColumn(rs, "occurred_at")));
    }
}

package com.evshare.earnings;

import com.evshare.common.config.UtcTime;
import com.evshare.payment.LedgerJournal;
import com.evshare.payment.LedgerJournal.Account;
import com.evshare.payment.LedgerJournal.Entry;
import com.evshare.payment.LedgerJournal.Type;
import com.evshare.payment.Payment;
import com.evshare.payment.Refund;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What hosts earn ({@code host_earnings}, BR-EARN). Rows are written only from verified payments
 * and completed refunds, together with their ledger entries, in the caller's transaction that
 * holds the booking's row lock. Rates come from the commission rule stored with the booking.
 */
@Service
public class HostEarnings {

    private final JdbcTemplate jdbc;
    private final LedgerJournal journal;
    private final Clock clock;

    HostEarnings(JdbcTemplate jdbc, LedgerJournal journal, Clock clock) {
        this.jdbc = jdbc;
        this.journal = journal;
        this.clock = clock;
    }

    /** The payment that confirmed the booking: PENDING earnings for the host and EVShare's commission. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void paymentConfirmed(Payment payment, Instant now) {
        Map<String, Object> terms = jdbc.queryForMap("SELECT c.host_profile_id AS host, r.rate_percent AS rate"
                + " FROM bookings b JOIN chargers c ON c.id = b.charger_id"
                + " JOIN commission_rules r ON r.id = b.commission_rule_id WHERE b.id = ?", payment.getBookingId());
        long host = ((Number) terms.get("host")).longValue();
        BigDecimal rate = (BigDecimal) terms.get("rate");
        CommissionSplit split = CommissionSplit.of(payment.getAmount(), rate);
        insert(host, payment.getBookingId(), payment.getId(), null, payment.getCurrency(), rate, split, "PENDING", null);
        journal.record(Type.PAYMENT_CAPTURED, payment.getBookingId(), payment.getId(), payment.getCurrency(), now,
                List.of(Entry.of(Account.PROVIDER_CLEARING, split.gross()),
                        new Entry(Account.HOST_PAYABLE, host, split.net().negate()),
                        Entry.of(Account.PLATFORM_COMMISSION, split.commission().negate())));
    }

    /**
     * A completed refund. Host and EVShare each give back their share, so that what stays is split as
     * if only that had been paid (BR-REF-04). A full refund before the payout reverses the earnings;
     * a refund after it becomes a negative entry for the next payout (BR-EARN-05).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void refundCompleted(Payment payment, Refund refund, Instant now) {
        List<Earned> found = jdbc.query("SELECT host_profile_id, commission_rate, status, available_at"
                + " FROM host_earnings WHERE payment_id = ? FOR UPDATE", (rs, n) -> new Earned(rs.getLong(1),
                rs.getBigDecimal(2), rs.getString(3), UtcTime.fromColumn(rs, "available_at")), payment.getId());
        if (found.isEmpty()) { // never paid for a booking: late or flagged
            journal.record(Type.REFUND_COMPLETED, payment.getBookingId(), refund.getId(), refund.getCurrency(), now,
                    List.of(Entry.of(Account.DRIVER_REFUNDABLE, refund.getAmount()),
                            Entry.of(Account.PROVIDER_CLEARING, refund.getAmount().negate())));
            return;
        }
        Earned earned = found.getFirst();
        CommissionSplit before = jdbc.queryForObject("SELECT SUM(gross_amount), SUM(commission_amount), SUM(net_amount)"
                + " FROM host_earnings WHERE payment_id = ? OR refund_id IN (SELECT id FROM refunds WHERE payment_id = ?)",
                (rs, n) -> new CommissionSplit(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3)),
                payment.getId(), payment.getId());
        CommissionSplit after = CommissionSplit.of(before.gross().subtract(refund.getAmount()), earned.rate());
        CommissionSplit change = after.minus(before);
        boolean waiting = earned.status().equals("PENDING") || earned.status().equals("ON_HOLD");
        insert(earned.host(), payment.getBookingId(), null, refund.getId(), payment.getCurrency(), earned.rate(), change,
                waiting ? earned.status() : "AVAILABLE", waiting ? earned.availableAt() : now);
        if (waiting && after.gross().signum() == 0) {
            jdbc.update("UPDATE host_earnings SET status = 'REVERSED', version = version + 1 WHERE payment_id = ?"
                    + " OR refund_id IN (SELECT id FROM refunds WHERE payment_id = ?)", payment.getId(), payment.getId());
        }
        journal.record(Type.REFUND_COMPLETED, payment.getBookingId(), refund.getId(), payment.getCurrency(), now,
                List.of(new Entry(Account.HOST_PAYABLE, earned.host(), change.net().negate()),
                        Entry.of(Account.PLATFORM_COMMISSION, change.commission().negate()),
                        Entry.of(Account.PROVIDER_CLEARING, change.gross())));
    }

    private record Earned(long host, BigDecimal rate, String status, Instant availableAt) {
    }

    private void insert(long host, long bookingId, Long paymentId, Long refundId, String currency, BigDecimal rate,
                        CommissionSplit split, String status, Instant availableAt) {
        jdbc.update("INSERT INTO host_earnings (host_profile_id, booking_id, entry_type, payment_id, refund_id, currency,"
                + " gross_amount, commission_rate, commission_amount, net_amount, status, available_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", host, bookingId,
                refundId == null ? "BOOKING_PAYMENT" : "REFUND_ADJUSTMENT", paymentId, refundId, currency, split.gross(),
                rate, split.commission(), split.net(), status, UtcTime.toColumn(availableAt));
    }

    /**
     * The booking is over (completed, or cancelled with money kept): its earnings become AVAILABLE
     * after the hold period {@code earnings.hold_days} (BR-EARN-03).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void bookingOver(long bookingId, Instant end) {
        int days = jdbc.query("SELECT setting_value FROM system_settings WHERE setting_key = 'earnings.hold_days'",
                rs -> rs.next() ? Integer.parseInt(rs.getString(1).trim()) : 7);
        jdbc.update("UPDATE host_earnings SET available_at = ?, version = version + 1 WHERE booking_id = ?"
                + " AND status = 'PENDING'", UtcTime.toColumn(end.plus(Duration.ofDays(days))), bookingId);
    }

    /** Releases earnings whose hold period is over, unless the booking has a dispute or an open refund. */
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 45_000)
    @Transactional
    public int release() {
        return jdbc.update("UPDATE host_earnings e JOIN bookings b ON b.id = e.booking_id"
                + " SET e.status = 'AVAILABLE', e.version = e.version + 1 WHERE e.status = 'PENDING'"
                + " AND e.available_at <= ? AND b.status IN ('COMPLETED', 'CANCELLED', 'REFUNDED')",
                UtcTime.toColumn(clock.instant()));
    }
}

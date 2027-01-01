package com.evshare.payment;

import com.evshare.common.config.UtcTime;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The double-entry ledger ({@code ledger_transactions}, {@code ledger_entries}). Every movement of
 * money is written once, in the same database transaction as the payment, refund or payout it
 * belongs to. Rows are only ever added.
 */
@Service
public class LedgerJournal {

    private final JdbcTemplate jdbc;

    LedgerJournal(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The type names the column that holds the source. */
    public enum Type {
        PAYMENT_CAPTURED("payment_id"), REFUND_COMPLETED("refund_id"), HOST_PAYOUT("payout_id");

        private final String sourceColumn;

        Type(String sourceColumn) {
            this.sourceColumn = sourceColumn;
        }
    }

    /**
     * PROVIDER_CLEARING: captured money at the provider. HOST_PAYABLE: owed to a host.
     * PLATFORM_COMMISSION: earned by EVShare. DRIVER_REFUNDABLE: captured without a booking to pay
     * for, so owed back to the driver. PLATFORM_BANK: EVShare's bank account (payouts).
     */
    public enum Account {
        PROVIDER_CLEARING, HOST_PAYABLE, PLATFORM_COMMISSION, DRIVER_REFUNDABLE, PLATFORM_BANK
    }

    /** @param debit positive = debit, negative = credit; zero entries are left out */
    public record Entry(Account account, Long hostProfileId, BigDecimal debit) {
        public static Entry of(Account account, BigDecimal debit) {
            return new Entry(account, null, debit);
        }
    }

    /** @param bookingId null for payouts only */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Type type, Long bookingId, long sourceId, String currency, Instant at, List<Entry> entries) {
        if (entries.stream().map(Entry::debit).reduce(BigDecimal.ZERO, BigDecimal::add).signum() != 0) {
            throw new IllegalStateException("Ledger entries of " + type + " " + sourceId + " do not balance");
        }
        jdbc.update("INSERT INTO ledger_transactions (transaction_type, booking_id, " + type.sourceColumn
                + ", currency, occurred_at) VALUES (?, ?, ?, ?, ?)", type.name(), bookingId, sourceId, currency,
                UtcTime.toColumn(at));
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        for (Entry e : entries) {
            if (e.debit().signum() != 0) {
                jdbc.update("INSERT INTO ledger_entries (transaction_id, account, host_profile_id, direction, amount)"
                        + " VALUES (?, ?, ?, ?, ?)", id, e.account().name(), e.hostProfileId(),
                        e.debit().signum() > 0 ? "DEBIT" : "CREDIT", e.debit().abs());
            }
        }
    }

    /** Captured money that pays for no booking: late, or not the ordered amount. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordRefundable(Payment payment, Instant at) {
        record(Type.PAYMENT_CAPTURED, payment.getBookingId(), payment.getId(), payment.getCapturedCurrency(), at,
                List.of(Entry.of(Account.PROVIDER_CLEARING, payment.getCapturedAmount()),
                        Entry.of(Account.DRIVER_REFUNDABLE, payment.getCapturedAmount().negate())));
    }
}

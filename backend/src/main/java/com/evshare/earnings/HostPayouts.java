package com.evshare.earnings;

import com.evshare.common.audit.AuditLogService;
import com.evshare.common.config.UtcTime;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.host.HostDirectory;
import com.evshare.payment.LedgerJournal;
import com.evshare.payment.LedgerJournal.Account;
import com.evshare.payment.LedgerJournal.Entry;
import com.evshare.payment.LedgerJournal.Type;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Records transfers to hosts that an admin made outside EVShare (BR-EARN-05). */
@Service
class HostPayouts {

    private final NamedParameterJdbcTemplate jdbc;
    private final LedgerJournal journal;
    private final HostDirectory hosts;
    private final AuditLogService audit;

    HostPayouts(NamedParameterJdbcTemplate jdbc, LedgerJournal journal, HostDirectory hosts, AuditLogService audit) {
        this.jdbc = jdbc;
        this.journal = journal;
        this.hosts = hosts;
        this.audit = audit;
    }

    /**
     * Marks exactly the given AVAILABLE earnings PAID_OUT. Their rows are locked first, so two
     * requests cannot pay the same earnings. The same request again returns the first payout.
     */
    @Transactional
    long record(long adminId, RecordPayoutRequest r, String ip) {
        HostDirectory.HostInfo host = hosts.findById(r.hostProfileId())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Host not found."));
        if (host.userId() == adminId) {
            throw new ApiException(ErrorCode.SELF_ACTION_NOT_ALLOWED);
        }
        String reference = r.externalReference().trim();
        List<Row> rows = jdbc.query("SELECT id, net_amount, currency, status, payout_id FROM host_earnings"
                + " WHERE host_profile_id = :host AND id IN (:ids) ORDER BY id FOR UPDATE",
                Map.of("host", host.hostProfileId(), "ids", r.earningIds()), (rs, n) -> new Row(rs.getLong(1),
                        rs.getBigDecimal(2), rs.getString(3), rs.getString(4), rs.getObject(5, Long.class)));
        List<Long> earlier = jdbc.queryForList("SELECT id FROM host_payouts WHERE host_profile_id = :host"
                + " AND external_reference = :reference", Map.of("host", host.hostProfileId(), "reference", reference),
                Long.class);
        if (!earlier.isEmpty()) {
            return repeated(earlier.getFirst(), r);
        }
        BigDecimal sum = rows.stream().map(Row::net).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (rows.size() != r.earningIds().size() || rows.stream().anyMatch(row -> !row.status().equals("AVAILABLE"))
                || rows.stream().map(Row::currency).distinct().count() != 1 || sum.compareTo(r.amount()) != 0) {
            throw new ApiException(ErrorCode.PAYOUT_MISMATCH);
        }
        String currency = rows.getFirst().currency();
        Map<String, Object> args = new HashMap<>();
        args.put("host", host.hostProfileId());
        args.put("amount", sum);
        args.put("currency", currency);
        args.put("method", r.method().name());
        args.put("reference", reference);
        args.put("paidAt", UtcTime.toColumn(r.paidAt()));
        args.put("admin", adminId);
        args.put("notes", r.notes());
        jdbc.update("INSERT INTO host_payouts (host_profile_id, amount, currency, method, external_reference, paid_at,"
                + " recorded_by_user_id, notes) VALUES (:host, :amount, :currency, :method, :reference, :paidAt, :admin,"
                + " :notes)", args);
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Map.of(), Long.class);
        jdbc.update("UPDATE host_earnings SET status = 'PAID_OUT', payout_id = :payout, version = version + 1"
                + " WHERE id IN (:ids)", Map.of("payout", id, "ids", r.earningIds()));
        journal.record(Type.HOST_PAYOUT, null, id, currency, r.paidAt(),
                List.of(new Entry(Account.HOST_PAYABLE, host.hostProfileId(), sum),
                        Entry.of(Account.PLATFORM_BANK, sum.negate())));
        audit.record(adminId, "PAYOUT_RECORDED", "HOST_PAYOUT", id, r.notes(), ip);
        return id;
    }

    private long repeated(long payoutId, RecordPayoutRequest r) {
        List<Long> paid = jdbc.queryForList("SELECT id FROM host_earnings WHERE payout_id = :id",
                Map.of("id", payoutId), Long.class);
        if (!new HashSet<>(paid).equals(r.earningIds())) {
            throw new ApiException(ErrorCode.PAYOUT_REFERENCE_USED);
        }
        return payoutId;
    }

    private record Row(long id, BigDecimal net, String currency, String status, Long payoutId) {
    }
}

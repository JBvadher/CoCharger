package com.evshare.payment;

import com.evshare.common.api.PageResponse;
import com.evshare.common.audit.AuditLogService;
import com.evshare.common.config.UtcTime;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Differences in the money records that an admin must look at ({@code reconciliation_issues}). */
@Service
public class ReconciliationIssues {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationIssues.class);

    private final JdbcTemplate jdbc;
    private final AuditLogService audit;
    private final Clock clock;

    ReconciliationIssues(JdbcTemplate jdbc, AuditLogService audit, Clock clock) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    public enum Type {
        /** The captured amount or currency is not the ordered one. */
        AMOUNT_MISMATCH,
        /** A second payment was captured for an order that was already paid. */
        DUPLICATE_CAPTURE,
        /** Money was returned at the provider without a refund in EVShare. */
        UNKNOWN_REFUND,
        /** The provider reports other amounts than EVShare. */
        PROVIDER_MISMATCH,
        /** The provider could not complete a refund. */
        REFUND_FAILED,
        /** Payment, refund, earnings, payout and ledger rows do not agree. */
        LEDGER_MISMATCH,
        /** A booking is confirmed or completed without a captured payment. */
        BOOKING_NOT_PAID
    }

    /** Opens an issue, or only notes that the open one was seen again. */
    public void report(Type type, String subject, String detail) {
        int rows = jdbc.update("INSERT INTO reconciliation_issues (issue_type, subject, detail, last_seen_at)"
                + " VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE detail = VALUES(detail),"
                + " last_seen_at = VALUES(last_seen_at)", type.name(), subject, Signatures.cut(detail, 500),
                UtcTime.toColumn(clock.instant()));
        if (rows == 1) { // 2 = updated
            log.error("Reconciliation issue {} for {}: {}", type, subject, detail);
        }
    }

    @Transactional
    Optional<Issue> resolve(long id, long adminId, String note, String ip) {
        int rows = jdbc.update("UPDATE reconciliation_issues SET status = 'RESOLVED', resolved_at = ?,"
                + " resolved_by_user_id = ?, resolution_note = ? WHERE id = ? AND status = 'OPEN'",
                UtcTime.toColumn(clock.instant()), adminId, note, id);
        if (rows == 0) {
            return Optional.empty();
        }
        // An accepted difference with the provider is not compared again until the payment changes.
        jdbc.update("UPDATE payments p JOIN reconciliation_issues i ON i.subject = CONCAT('payment:', p.id)"
                + " SET p.reconciled_at = i.resolved_at WHERE i.id = ? AND i.issue_type = 'PROVIDER_MISMATCH'", id);
        audit.record(adminId, "RECONCILIATION_ISSUE_RESOLVED", "RECONCILIATION_ISSUE", id, note, ip);
        return jdbc.query("SELECT * FROM reconciliation_issues WHERE id = ?", ISSUE, id).stream().findFirst();
    }

    PageResponse<Issue> list(boolean resolved, int page, int size) {
        String status = resolved ? "RESOLVED" : "OPEN";
        long total = jdbc.queryForObject("SELECT COUNT(*) FROM reconciliation_issues WHERE status = ?", Long.class, status);
        return new PageResponse<>(jdbc.query("SELECT * FROM reconciliation_issues WHERE status = ? ORDER BY id DESC"
                + " LIMIT ? OFFSET ?", ISSUE, status, size, (long) page * size), page, size, total,
                (int) Math.ceilDiv(total, size));
    }

    Run run(long id) {
        return jdbc.queryForObject("SELECT * FROM reconciliation_runs WHERE id = ?", RUN, id);
    }

    PageResponse<Run> runs(int page, int size) {
        long total = jdbc.queryForObject("SELECT COUNT(*) FROM reconciliation_runs", Long.class);
        return new PageResponse<>(jdbc.query("SELECT * FROM reconciliation_runs ORDER BY id DESC LIMIT ? OFFSET ?", RUN,
                size, (long) page * size), page, size, total, (int) Math.ceilDiv(total, size));
    }

    /** @param subject what it is about, such as {@code payment:12} */
    public record Issue(long id, Type type, String subject, String detail, boolean resolved, Instant firstSeenAt,
                        Instant lastSeenAt, Instant resolvedAt, String resolutionNote) {
    }

    /** @param providerErrors checks that could not be made because the provider did not answer */
    public record Run(long id, Instant startedAt, Instant finishedAt, int ordersChecked, int refundsChecked,
                      int paymentsCompared, int providerErrors, int openIssues) {
    }

    private static final RowMapper<Issue> ISSUE = (rs, n) -> new Issue(rs.getLong("id"),
            Type.valueOf(rs.getString("issue_type")), rs.getString("subject"), rs.getString("detail"),
            rs.getString("status").equals("RESOLVED"), UtcTime.fromColumn(rs, "created_at"),
            UtcTime.fromColumn(rs, "last_seen_at"), UtcTime.fromColumn(rs, "resolved_at"),
            rs.getString("resolution_note"));
    private static final RowMapper<Run> RUN = (rs, n) -> new Run(rs.getLong("id"), UtcTime.fromColumn(rs, "started_at"),
            UtcTime.fromColumn(rs, "created_at"), rs.getInt("orders_checked"), rs.getInt("refunds_checked"),
            rs.getInt("payments_compared"), rs.getInt("provider_errors"), rs.getInt("open_issues"));
}

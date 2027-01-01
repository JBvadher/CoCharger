package com.evshare.earnings;

import com.evshare.common.api.PageResponse;
import com.evshare.common.config.AppProperties;
import com.evshare.common.config.UtcTime;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of earnings and payouts, for the host's dashboard and for admins. */
@Service
class EarningsQueries {

    private static final String EARNINGS = " FROM host_earnings e JOIN bookings b ON b.id = e.booking_id"
            + " JOIN chargers c ON c.id = b.charger_id WHERE e.host_profile_id = :host";
    private static final String PERIOD = " AND (:charger IS NULL OR c.id = :charger)"
            + " AND (:from IS NULL OR e.created_at >= :from) AND (:to IS NULL OR e.created_at < :to)";
    private static final String TOTALS = " COUNT(DISTINCT IF(e.entry_type = 'BOOKING_PAYMENT' AND e.status <> 'REVERSED',"
            + " e.booking_id, NULL)) AS bookings, COALESCE(SUM(e.gross_amount), 0) AS gross,"
            + " COALESCE(SUM(e.commission_amount), 0) AS commission, COALESCE(SUM(e.net_amount), 0) AS net";
    private static final RowMapper<EarningResponse> EARNING = (rs, n) -> new EarningResponse(rs.getLong("id"),
            rs.getString("reference"), rs.getLong("charger_id"), rs.getString("title"), rs.getString("entry_type"),
            rs.getBigDecimal("gross_amount"), rs.getBigDecimal("commission_rate"), rs.getBigDecimal("commission_amount"),
            rs.getBigDecimal("net_amount"), rs.getString("currency"), EarningStatus.valueOf(rs.getString("status")),
            UtcTime.fromColumn(rs, "available_at"), rs.getObject("payout_id", Long.class),
            UtcTime.fromColumn(rs, "created_at"));
    private static final String EARNING_COLUMNS = "SELECT e.id, b.reference, b.charger_id, c.title, e.entry_type,"
            + " e.gross_amount, e.commission_rate, e.commission_amount, e.net_amount, e.currency, e.status,"
            + " e.available_at, e.payout_id, e.created_at";
    private static final String PAYOUTS = " FROM host_payouts o JOIN host_profiles h ON h.id = o.host_profile_id"
            + " WHERE (:host IS NULL OR o.host_profile_id = :host)";
    private static final String PAYOUT_COLUMNS = "SELECT o.id, o.host_profile_id, h.display_name, o.amount, o.currency,"
            + " o.method, o.external_reference, o.paid_at";
    private static final String DUE = "SELECT h.id, h.display_name, h.status, h.payout_account_holder,"
            + " h.payout_bank_name, h.payout_bank_routing_code, h.payout_account_last4, e.currency,"
            + " SUM(e.net_amount) AS amount, COUNT(*) AS entries FROM host_earnings e"
            + " JOIN host_profiles h ON h.id = e.host_profile_id"
            + " WHERE e.status = 'AVAILABLE' AND (:host IS NULL OR h.id = :host) GROUP BY h.id, e.currency";

    private final NamedParameterJdbcTemplate jdbc;
    private final AppProperties app;

    EarningsQueries(NamedParameterJdbcTemplate jdbc, AppProperties app) {
        this.jdbc = jdbc;
        this.app = app;
    }

    /** @param from first and {@code to} last day of the period, in the platform's time zone */
    @Transactional(readOnly = true)
    EarningsSummary summary(long host, Long chargerId, LocalDate from, LocalDate to) {
        Map<String, Object> args = args(host, chargerId, from, to);
        Map<String, BigDecimal> byStatus = new HashMap<>();
        jdbc.query("SELECT e.status, SUM(e.net_amount)" + EARNINGS
                + " AND (:charger IS NULL OR c.id = :charger) GROUP BY e.status", args, rs -> {
                    byStatus.put(rs.getString(1), rs.getBigDecimal(2));
                });
        EarningsSummary.Period period = jdbc.queryForObject("SELECT" + TOTALS + EARNINGS + PERIOD, args, (rs, n) ->
                new EarningsSummary.Period(from, to, rs.getInt("bookings"), rs.getBigDecimal("gross"),
                        rs.getBigDecimal("commission"), rs.getBigDecimal("net")));
        List<EarningsSummary.ChargerEarnings> chargers = jdbc.query("SELECT c.id, c.title," + TOTALS + EARNINGS + PERIOD
                + " GROUP BY c.id, c.title ORDER BY net DESC, c.id", args, (rs, n) -> new EarningsSummary.ChargerEarnings(
                rs.getLong("id"), rs.getString("title"), rs.getInt("bookings"), rs.getBigDecimal("gross"),
                rs.getBigDecimal("commission"), rs.getBigDecimal("net")));
        return new EarningsSummary(app.currency(), sum(byStatus, EarningStatus.PENDING),
                sum(byStatus, EarningStatus.AVAILABLE), sum(byStatus, EarningStatus.ON_HOLD),
                sum(byStatus, EarningStatus.PAID_OUT), period, chargers);
    }

    private static BigDecimal sum(Map<String, BigDecimal> byStatus, EarningStatus status) {
        return byStatus.getOrDefault(status.name(), new BigDecimal("0.00"));
    }

    @Transactional(readOnly = true)
    PageResponse<EarningResponse> earnings(long host, EarningStatus status, Long chargerId, LocalDate from, LocalDate to,
                                           int page, int size) {
        Map<String, Object> args = args(host, chargerId, from, to);
        args.put("status", status == null ? null : status.name());
        String where = EARNINGS + PERIOD + " AND (:status IS NULL OR e.status = :status)";
        return page(EARNING_COLUMNS, where, " ORDER BY e.id DESC", args, page, size, EARNING);
    }

    /** @param host null for the payouts of all hosts */
    @Transactional(readOnly = true)
    PageResponse<PayoutResponse> payouts(Long host, int page, int size) {
        return page(PAYOUT_COLUMNS, PAYOUTS, " ORDER BY o.paid_at DESC, o.id DESC", args(host, null, null, null), page,
                size, payout(false));
    }

    @Transactional(readOnly = true)
    PayoutResponse payout(Long host, long payoutId) {
        Map<String, Object> args = args(host, null, null, null);
        args.put("id", payoutId);
        return jdbc.query(PAYOUT_COLUMNS + PAYOUTS + " AND o.id = :id", args, payout(true)).stream().findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Payout not found."));
    }

    private RowMapper<PayoutResponse> payout(boolean withEarnings) {
        return (rs, n) -> new PayoutResponse(rs.getLong("id"), rs.getLong("host_profile_id"),
                rs.getString("display_name"), rs.getBigDecimal("amount"), rs.getString("currency"),
                PayoutMethod.valueOf(rs.getString("method")), rs.getString("external_reference"),
                UtcTime.fromColumn(rs, "paid_at"), withEarnings ? jdbc.query(EARNING_COLUMNS + EARNINGS
                        + " AND e.payout_id = :payout ORDER BY e.id", Map.of("host", rs.getLong("host_profile_id"),
                        "payout", rs.getLong("id")), EARNING) : null);
    }

    /** Hosts with AVAILABLE earnings, largest amount first. */
    @Transactional(readOnly = true)
    PageResponse<DuePayout> due(int page, int size) {
        return page("SELECT *", " FROM (" + DUE + ") d WHERE TRUE", " ORDER BY d.amount DESC, d.id",
                args(null, null, null, null), page, size, due(false));
    }

    @Transactional(readOnly = true)
    DuePayout due(long host) {
        return jdbc.query(DUE, args(host, null, null, null), due(true)).stream().findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "This host has nothing to be paid out."));
    }

    private RowMapper<DuePayout> due(boolean withEarnings) {
        return (rs, n) -> new DuePayout(rs.getLong("id"), rs.getString("display_name"), rs.getString("status"),
                rs.getBigDecimal("amount"), rs.getString("currency"), rs.getInt("entries"),
                rs.getString("payout_account_holder"), rs.getString("payout_bank_name"),
                rs.getString("payout_bank_routing_code"), rs.getString("payout_account_last4"), withEarnings
                        ? jdbc.query(EARNING_COLUMNS + EARNINGS + " AND e.status = 'AVAILABLE' ORDER BY e.id",
                                Map.of("host", rs.getLong("id")), EARNING) : null);
    }

    private <T> PageResponse<T> page(String columns, String where, String order, Map<String, Object> args, int page,
                                     int size, RowMapper<T> mapper) {
        long total = jdbc.queryForObject("SELECT COUNT(*)" + where, args, Long.class);
        args.put("limit", size);
        args.put("offset", (long) page * size);
        return new PageResponse<>(jdbc.query(columns + where + order + " LIMIT :limit OFFSET :offset", args, mapper), page,
                size, total, (int) Math.ceilDiv(total, size));
    }

    private Map<String, Object> args(Long host, Long chargerId, LocalDate from, LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "The end of the period is before its start.");
        }
        Map<String, Object> args = new HashMap<>();
        args.put("host", host);
        args.put("charger", chargerId);
        args.put("from", from == null ? null
                : UtcTime.toColumn(from.atStartOfDay(app.defaultTimeZone()).toInstant()));
        args.put("to", to == null ? null
                : UtcTime.toColumn(to.plusDays(1).atStartOfDay(app.defaultTimeZone()).toInstant()));
        return args;
    }
}

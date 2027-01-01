package com.evshare.earnings;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * A host's money at a glance. Every figure is the sum of earnings rows (BR-EARN-06).
 *
 * @param pending   waiting for the end of bookings and the hold period
 * @param available ready for the next payout; refunds after a payout are already taken off
 * @param period    what was earned between the two dates
 */
public record EarningsSummary(String currency, BigDecimal pending, BigDecimal available, BigDecimal onHold,
                              BigDecimal paidOut, Period period, List<ChargerEarnings> chargers) {

    /** @param gross paid by drivers minus refunds; {@code from}/{@code to} are null when not limited */
    public record Period(LocalDate from, LocalDate to, int bookings, BigDecimal gross, BigDecimal commission,
                         BigDecimal net) {
    }

    public record ChargerEarnings(long chargerId, String chargerName, int bookings, BigDecimal gross,
                                  BigDecimal commission, BigDecimal net) {
    }
}

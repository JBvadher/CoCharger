package com.evshare.earnings;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CommissionSplitTest {

    @ParameterizedTest
    @CsvSource({"160.00, 12.00, 19.20, 140.80", "0.01, 12.00, 0.00, 0.01", "99.99, 12.50, 12.50, 87.49",
            "0.20, 2.50, 0.01, 0.19", "50.00, 0.00, 0.00, 50.00", "50.00, 100.00, 50.00, 0.00"})
    void commissionIsRoundedHalfUpAndTheHostGetsTheRest(BigDecimal gross, BigDecimal rate, String commission, String net) {
        assertThat(CommissionSplit.of(gross, rate)).isEqualTo(
                new CommissionSplit(gross, new BigDecimal(commission), new BigDecimal(net)));
    }

    /** Refunding in odd parts never leaves a paisa behind. */
    @Test
    void partialRefundsAddUpToTheFullAmount() {
        BigDecimal rate = new BigDecimal("12.00");
        CommissionSplit left = CommissionSplit.of(new BigDecimal("100.01"), rate);
        BigDecimal commission = left.commission();
        BigDecimal net = left.net();
        for (String refund : new String[] {"33.33", "0.01", "33.34", "33.33"}) {
            CommissionSplit after = CommissionSplit.of(left.gross().subtract(new BigDecimal(refund)), rate);
            CommissionSplit change = after.minus(left);
            commission = commission.add(change.commission());
            net = net.add(change.net());
            left = after;
        }
        assertThat(left.gross()).isEqualByComparingTo("0");
        assertThat(commission).isEqualByComparingTo("0");
        assertThat(net).isEqualByComparingTo("0");
    }
}

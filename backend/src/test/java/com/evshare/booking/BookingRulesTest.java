package com.evshare.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

/** Price, cancellation policy and status transitions without a database. */
class BookingRulesTest {

    static final Instant START = Instant.parse("2027-01-10T10:00:00Z");

    @ParameterizedTest(name = "{0}/h, minimum {1}, {2} min = {3}")
    @CsvSource({
            "80.00,       ,  90, 120.00",
            "80.00, 150.00,  90, 150.00",
            "80.00, 120.00,  90, 120.00",
            "80.00, 100.00,  90, 120.00",
            "33.33,       ,  30,  16.67",
            "99.99,       , 690, 1149.89",
            "0.01 ,       ,  30,   0.01"})
    void priceIsTimeBasedWithAMinimum(BigDecimal rate, BigDecimal minimum, long minutes, BigDecimal total) {
        BookingPrice price = BookingPrice.of(rate, minimum, minutes);
        assertThat(price.total()).isEqualTo(total);
        assertThat(price.items().stream().map(BookingPrice.Item::amount).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo(total);
    }

    @ParameterizedTest(name = "{0} before start → {1}%, {2}")
    @CsvSource({"PT48H, 100.00, 161.01", "PT24H, 100.00, 161.01", "PT23H59M59.999999S, 50.00, 80.51",
            "PT2H, 50.00, 80.51", "PT1H59M59.999999S, 0.00, 0.00", "PT0S, 0.00, 0.00"})
    void driverRefundFollowsInclusiveThresholds(Duration before, BigDecimal percent, BigDecimal refund) {
        BigDecimal actual = new CancellationPolicy(24, 2, new BigDecimal("50.00"))
                .driverRefundPercent(START, START.minus(before));
        assertThat(actual).isEqualByComparingTo(percent);
        assertThat(CancellationPolicy.refundAmount(new BigDecimal("161.01"), actual)).isEqualTo(refund);
    }

    @ParameterizedTest
    @EnumSource(BookingStatus.class)
    void onlyListedTransitionsAreAllowed(BookingStatus from) {
        Map<BookingStatus, Set<BookingStatus>> expected = Map.of(
                BookingStatus.PENDING_PAYMENT, Set.of(BookingStatus.CONFIRMED, BookingStatus.EXPIRED,
                        BookingStatus.CANCELLED),
                BookingStatus.CONFIRMED, Set.of(BookingStatus.IN_PROGRESS, BookingStatus.COMPLETED,
                        BookingStatus.CANCELLED),
                BookingStatus.IN_PROGRESS, Set.of(BookingStatus.COMPLETED, BookingStatus.DISPUTED),
                BookingStatus.COMPLETED, Set.of(BookingStatus.DISPUTED),
                BookingStatus.DISPUTED, Set.of(BookingStatus.COMPLETED, BookingStatus.REFUND_PENDING),
                BookingStatus.EXPIRED, Set.of(BookingStatus.CONFIRMED, BookingStatus.REFUND_PENDING),
                BookingStatus.CANCELLED, Set.of(BookingStatus.REFUND_PENDING),
                BookingStatus.REFUND_PENDING, Set.of(BookingStatus.REFUNDED),
                BookingStatus.REFUNDED, Set.of());
        BookingStatusChangeRepository history = Mockito.mock(BookingStatusChangeRepository.class);
        BookingLifecycle lifecycle = new BookingLifecycle(history);
        int allowed = 0;
        for (BookingStatus to : BookingStatus.values()) {
            Booking booking = new Booking();
            ReflectionTestUtils.setField(booking, "id", 1L);
            booking.setStatus(from);
            if (expected.get(from).contains(to)) {
                lifecycle.change(booking, to, BookingActor.SYSTEM, null, null, START);
                assertThat(booking.getStatus()).isEqualTo(to);
                allowed++;
            } else {
                assertThatThrownBy(() -> lifecycle.change(booking, to, BookingActor.SYSTEM, null, null, START))
                        .isInstanceOfSatisfying(ApiException.class,
                                e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_BOOKING_STATE));
                assertThat(booking.getStatus()).isEqualTo(from);
            }
        }
        Mockito.verify(history, Mockito.times(allowed)).save(Mockito.any());
    }

    @Test
    void holdEndsExactlyAtItsExpiry() {
        BookingHold hold = new BookingHold(1, START, START.plusSeconds(600));
        assertThat(hold.isActive(START.plusSeconds(599))).isTrue();
        assertThat(hold.isActive(START.plusSeconds(600))).isFalse();
        hold.release(BookingStatus.CONFIRMED, START);
        assertThat(hold.isActive(START)).isFalse();
    }
}

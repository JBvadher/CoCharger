package com.evshare.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.evshare.charger.AvailabilityTestAccess;
import com.evshare.charger.ChargerReservations;
import com.evshare.common.error.ApiException;
import com.evshare.payment.PaymentGateway.PaymentProof;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Simultaneous booking, payment, cancellation and blocking against MySQL 8.4 with real parallel
 * transactions (NFR-11, docs/architecture.md §7.3). All threads are released by one latch.
 */
@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class BookingConcurrencyIT extends BookingItSupport {

    @Autowired
    ApplicationContext context;
    @Autowired
    ChargerReservations reservations;
    @Autowired
    PlatformTransactionManager transactionManager;

    @RepeatedTest(5)
    void oneOfSixteenDriversGetsTheSlot() throws Exception {
        List<Driver> drivers = drivers(16);
        List<String> results = together(drivers.stream().map(d -> task(() -> book(d, "10:00", 120))).toList());
        assertThat(Collections.frequency(results, "OK")).isEqualTo(1);
        assertThat(Collections.frequency(results, "SLOT_UNAVAILABLE")).isEqualTo(15);
        assertThat(count("bookings", "charger_id = ?", charger)).isEqualTo(1);
    }

    @RepeatedTest(3)
    void mixedOverlappingRequestsNeverDoubleBook() throws Exception {
        Random random = new Random();
        List<Callable<String>> tasks = new ArrayList<>();
        for (Driver d : drivers(24)) {
            String start = "%02d:%s".formatted(8 + random.nextInt(6), random.nextBoolean() ? "00" : "30");
            int minutes = 30 * (1 + random.nextInt(6));
            tasks.add(task(() -> book(d, start, minutes)));
        }
        List<String> results = together(tasks);
        assertThat(results).containsOnly("OK", "SLOT_UNAVAILABLE").contains("OK");
        assertThat(count("bookings", "charger_id = ?", charger)).isEqualTo(Collections.frequency(results, "OK"));
        assertThat(doubleBookings()).isZero();
    }

    @Test
    void backToBackBookingsAllSucceed() throws Exception {
        List<Driver> drivers = drivers(8);
        List<String> results = together(IntStream.range(0, 8)
                .mapToObj(i -> task(() -> book(drivers.get(i), "%02d:00".formatted(8 + i), 60))).toList());
        assertThat(results).containsOnly("OK");
        assertThat(doubleBookings()).isZero();
    }

    @Test
    void anotherChargerDoesNotWait() throws Exception {
        long other = charger();
        Driver waiting = driver();
        Driver free = driver();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Long> blocked = new TransactionTemplate(transactionManager).execute(tx -> {
                reservations.lock(charger);
                Future<Long> first = pool.submit(() -> book(waiting, "10:00", 60));
                try {
                    pool.submit(() -> bookings.create(free.user(), request(free, other, "10:00", 60), key()))
                            .get(5, TimeUnit.SECONDS);
                    Thread.sleep(300);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                assertThat(first.isDone()).as("waits for the charger lock").isFalse();
                return first;
            });
            assertThat(blocked.get(5, TimeUnit.SECONDS)).isPositive();
        }
    }

    @Test
    void oneIdempotencyKeyMakesOneBooking() throws Exception {
        Driver d = driver();
        String key = key();
        List<Long> ids = Collections.synchronizedList(new ArrayList<>());
        List<String> results = together(Collections.nCopies(8, task(() ->
                ids.add(bookings.create(d.user(), request(d, charger, "10:00", 60), key).bookingId()))));
        assertThat(results).containsOnly("OK");
        assertThat(ids).hasSize(8).containsOnly(ids.getFirst());
        assertThat(count("bookings", "driver_user_id = ?", d.id())).isEqualTo(1);
    }

    @Test
    void pendingLimitHoldsForParallelRequestsOfOneDriver() throws Exception {
        Driver d = driver();
        // Different chargers, so only the lock on the driver's row can serialise the requests.
        List<Long> chargers = IntStream.range(0, 8).mapToObj(i -> charger()).toList();
        List<String> results = together(IntStream.range(0, 8).mapToObj(i -> task(() -> bookings.create(d.user(),
                request(d, chargers.get(i), "%02d:00".formatted(8 + i), 60), key()))).toList());
        assertThat(Collections.frequency(results, "OK")).isEqualTo(3);
        assertThat(Collections.frequency(results, "TOO_MANY_PENDING")).isEqualTo(5);
    }

    @RepeatedTest(5)
    void aHostBlockAndABookingNeverBothWin() throws Exception {
        Driver d = driver();
        List<String> results = together(List.of(task(() -> book(d, "10:00", 120)),
                task(() -> AvailabilityTestAccess.block(context, host, charger, at("11:00"), at("13:00")))));
        assertThat(Collections.frequency(results, "OK")).as(results.toString()).isEqualTo(1);
        assertThat(results).containsAnyOf("SLOT_BLOCKED", "BLOCK_OVERLAPS_BOOKING");
    }

    @Test
    void parallelPaymentStartsShareOneOrderAndRepeatedResultsConfirmOnce() throws Exception {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        List<String> orders = Collections.synchronizedList(new ArrayList<>());
        assertThat(together(Collections.nCopies(6, task(() -> orders.add(order(d, id).orderId())))))
                .containsOnly("OK");
        assertThat(orders).containsOnly(orders.getFirst());
        assertThat(count("payments", "booking_id = ?", id)).isEqualTo(1);

        PaymentProof proof = order(d, id);
        assertThat(together(Collections.nCopies(6, task(() -> payments.verify(d.id(), reference(id), proof)))))
                .containsOnly("OK");
        assertThat(history(id)).isEqualTo("PENDING_PAYMENT CONFIRMED");
    }

    /** Payment and cancellation at once: either order ends with the money returned exactly once. */
    @RepeatedTest(5)
    void paymentAndCancellationRefundExactlyOnce() throws Exception {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        PaymentProof proof = order(d, id);
        assertThat(together(List.of(task(() -> payments.verify(d.id(), reference(id), proof)),
                task(() -> cancellations.cancelByDriver(d.id(), reference(id), null)),
                task(() -> cancellations.cancelByDriver(d.id(), reference(id), null))))).containsOnly("OK");
        assertThat(history(id)).isIn("PENDING_PAYMENT CONFIRMED CANCELLED REFUND_PENDING REFUNDED",
                "PENDING_PAYMENT CANCELLED REFUND_PENDING REFUNDED");
        assertThat(jdbc.queryForObject("SELECT CONCAT(COUNT(*), ' ', SUM(r.amount)) FROM refunds r JOIN payments p"
                + " ON p.id = r.payment_id WHERE p.booking_id = ?", String.class, id)).isEqualTo("1 160.00");
    }

    /** A late payment, a new driver and the expiry job compete for the same time. */
    @RepeatedTest(8)
    void latePaymentAndNewBookingNeverShareTheSlot() throws Exception {
        Driver late = driver();
        Driver fresh = driver();
        long id = book(late, "10:00", 120);
        PaymentProof proof = order(late, id);
        endHold(id);
        List<String> results = together(List.of(task(() -> payments.verify(late.id(), reference(id), proof)),
                task(() -> book(fresh, "11:00", 120)), task(() -> bookings.expireHolds())));
        assertThat(results.get(0)).isEqualTo("OK");
        boolean kept = status(id).equals("CONFIRMED");
        assertThat(status(id)).isIn("CONFIRMED", "REFUNDED");
        assertThat(results.get(1)).isEqualTo(kept ? "SLOT_UNAVAILABLE" : "OK");
        assertThat(doubleBookings()).isZero();
        history(id);
    }

    // ------------------------------------------------------------ helpers

    private List<Driver> drivers(int n) {
        return IntStream.range(0, n).mapToObj(i -> driver()).toList();
    }

    private interface Work {
        void run() throws Exception;
    }

    /** "OK" or the business error code; any other exception fails the test. */
    private static Callable<String> task(Work work) {
        return () -> {
            try {
                work.run();
                return "OK";
            } catch (ApiException e) {
                return e.code().name();
            }
        };
    }

    private static List<String> together(List<Callable<String>> tasks) throws Exception {
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(tasks.size())) {
            List<Future<String>> running = tasks.stream().map(t -> pool.submit(() -> {
                ready.countDown();
                go.await();
                return t.call();
            })).toList();
            ready.await();
            go.countDown();
            List<String> results = new ArrayList<>();
            for (Future<String> f : running) {
                results.add(f.get(40, TimeUnit.SECONDS));
            }
            return results;
        }
    }
}

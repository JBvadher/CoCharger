package com.evshare.booking;

import java.util.function.Supplier;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs a booking transaction and repeats it once if MySQL rolled it back for a deadlock or lock
 * timeout. A second failure becomes {@code 503 TRY_AGAIN}. Work passed in must not call providers.
 */
@Component
class BookingTransactions {

    private final TransactionTemplate template;

    BookingTransactions(PlatformTransactionManager manager) {
        this.template = new TransactionTemplate(manager);
    }

    <T> T run(Supplier<T> work) {
        try {
            return template.execute(status -> work.get());
        } catch (PessimisticLockingFailureException e) {
            return template.execute(status -> work.get());
        }
    }
}

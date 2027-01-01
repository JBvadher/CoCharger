package com.evshare.payment;

import org.springframework.context.ApplicationContext;

/** Lets tests of other packages start a reconciliation run. */
public final class ReconciliationTestAccess {

    private ReconciliationTestAccess() {
    }

    public static void run(ApplicationContext context) {
        context.getBean(PaymentReconciliation.class).run(null);
    }
}

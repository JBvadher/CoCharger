package com.evshare.charger;

import java.math.BigDecimal;

/**
 * AC or DC charger ({@code chargers.charger_type}) with its plausible power range: AC up to
 * 43 kW (three-phase Type 2), DC from 5 kW up to the schema limit of 350 kW.
 */
public enum ChargerType {
    AC(new BigDecimal("0.1"), new BigDecimal("43.0")),
    DC(new BigDecimal("5.0"), new BigDecimal("350.0"));

    private final BigDecimal minKw;
    private final BigDecimal maxKw;

    ChargerType(BigDecimal minKw, BigDecimal maxKw) {
        this.minKw = minKw;
        this.maxKw = maxKw;
    }

    BigDecimal minKw() {
        return minKw;
    }

    BigDecimal maxKw() {
        return maxKw;
    }
}

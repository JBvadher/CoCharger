package com.evshare.booking;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Time-based price (BR-PAY-02): hourly rate × minutes / 60, at least the minimum price, rounded
 * HALF_UP to 2 decimals. The items always add up to the total.
 */
record BookingPrice(BigDecimal total, List<Item> items) {

    enum ItemType {
        TIME_CHARGE, MINIMUM_PRICE_ADJUSTMENT
    }

    /** @param quantity hours for TIME_CHARGE, otherwise 1 */
    record Item(ItemType type, String description, BigDecimal quantity, BigDecimal unitAmount, BigDecimal amount) {
    }

    static BookingPrice of(BigDecimal hourlyRate, BigDecimal minimumPrice, long minutes) {
        BigDecimal charge = hourlyRate.multiply(BigDecimal.valueOf(minutes))
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
        BigDecimal hours = BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
        List<Item> items = new ArrayList<>();
        items.add(new Item(ItemType.TIME_CHARGE, "Charging time", hours, hourlyRate, charge));
        if (minimumPrice == null || minimumPrice.compareTo(charge) <= 0) {
            return new BookingPrice(charge, items);
        }
        BigDecimal adjustment = minimumPrice.subtract(charge);
        items.add(new Item(ItemType.MINIMUM_PRICE_ADJUSTMENT, "Minimum price per booking", BigDecimal.ONE, adjustment,
                adjustment));
        return new BookingPrice(minimumPrice.setScale(2, RoundingMode.HALF_UP), items);
    }
}

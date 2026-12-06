package com.evshare.charger;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Random;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class PublicLocationTest {

    static final BigDecimal LAT = new BigDecimal("12.971900");
    static final BigDecimal LNG = new BigDecimal("77.641200");

    @RepeatedTest(50)
    void publicPointIs200To500MetresAway() {
        PublicLocation location = PublicLocation.obfuscate(LAT, LNG);
        double metres = distanceMetres(LAT.doubleValue(), LNG.doubleValue(), location.latitude().doubleValue(),
                location.longitude().doubleValue());
        assertThat(metres).isBetween(199.0, 501.0);
        assertThat(location.latitude().scale()).isEqualTo(6);
        assertThat(location.longitude().scale()).isEqualTo(6);
    }

    @Test
    void offsetIsRandomPerCall() {
        assertThat(PublicLocation.obfuscate(LAT, LNG, new Random(1)))
                .isNotEqualTo(PublicLocation.obfuscate(LAT, LNG, new Random(2)));
    }

    static double distanceMetres(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * 6_371_000 * Math.asin(Math.sqrt(a));
    }
}

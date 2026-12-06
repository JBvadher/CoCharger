package com.evshare.charger;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.util.random.RandomGenerator;

/**
 * Public (obfuscated) coordinates of a charger (BR-PRIV-02): the exact point moved by a random
 * distance of 200–500 m in a random direction. The result is stored with the listing and only
 * recomputed when the exact location changes, so repeated requests cannot be averaged (E30).
 */
record PublicLocation(BigDecimal latitude, BigDecimal longitude) {

    static final double MIN_OFFSET_M = 200;
    static final double MAX_OFFSET_M = 500;
    private static final double METRES_PER_DEGREE_LAT = 111_320;
    private static final RandomGenerator RANDOM = new SecureRandom();

    static PublicLocation obfuscate(BigDecimal latitude, BigDecimal longitude) {
        return obfuscate(latitude, longitude, RANDOM);
    }

    static PublicLocation obfuscate(BigDecimal latitude, BigDecimal longitude, RandomGenerator random) {
        double distance = random.nextDouble(MIN_OFFSET_M, MAX_OFFSET_M);
        double bearing = random.nextDouble(0, 2 * Math.PI);
        double lat = latitude.doubleValue();
        double dLat = distance * Math.cos(bearing) / METRES_PER_DEGREE_LAT;
        double dLng = distance * Math.sin(bearing) / (METRES_PER_DEGREE_LAT * Math.max(0.01, Math.cos(Math.toRadians(lat))));
        double newLat = Math.max(-90, Math.min(90, lat + dLat));
        double newLng = longitude.doubleValue() + dLng;
        if (newLng > 180) {
            newLng -= 360;
        } else if (newLng < -180) {
            newLng += 360;
        }
        return new PublicLocation(BigDecimal.valueOf(newLat).setScale(6, RoundingMode.HALF_UP),
                BigDecimal.valueOf(newLng).setScale(6, RoundingMode.HALF_UP));
    }
}

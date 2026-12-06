package com.evshare.charger;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** One row of a listing list (host's own listings, admin review queue). */
public record ChargerListingSummary(long id, long hostProfileId, String name, ChargerStatus status, String city,
                                    String locality, ChargerType chargerType, List<String> connectorTypes,
                                    BigDecimal powerKw, String currency, BigDecimal hourlyRate, int photoCount,
                                    Long coverPhotoId, Instant submittedAt, Instant updatedAt) {
}

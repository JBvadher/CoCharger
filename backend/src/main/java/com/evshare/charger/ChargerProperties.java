package com.evshare.charger;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Listing photo settings ({@code app.charger.*}).
 *
 * @param maxPhotoBytes   largest upload accepted (default 5 MB, also capped by the multipart limit)
 * @param maxPhotos       photos per listing
 * @param photoMaxEdgePx  stored photos are scaled down so their longer side is at most this
 */
@Validated
@ConfigurationProperties("app.charger")
public record ChargerProperties(
        @Min(1024) @Max(20 * 1024 * 1024) @DefaultValue("5242880") int maxPhotoBytes,
        @Min(1) @Max(30) @DefaultValue("10") int maxPhotos,
        @Min(640) @Max(4096) @DefaultValue("1920") int photoMaxEdgePx) {
}

package com.evshare.charger;

import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** HTTP response for a listing photo (re-encoded JPEG without metadata). */
final class ChargerPhotoResponses {

    private ChargerPhotoResponses() {
    }

    /** For the owner or an admin: never cached. */
    static ResponseEntity<byte[]> of(ChargerListingService.Photo photo) {
        return of(photo, CacheControl.noStore());
    }

    /** For anyone: a photo never changes under its id, but it must disappear soon after the listing does. */
    static ResponseEntity<byte[]> publicPhoto(ChargerListingService.Photo photo) {
        return of(photo, CacheControl.maxAge(Duration.ofHours(1)).cachePublic());
    }

    private static ResponseEntity<byte[]> of(ChargerListingService.Photo photo, CacheControl cache) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(photo.contentType()))
                .cacheControl(cache)
                .header("X-Content-Type-Options", "nosniff")
                .body(photo.content());
    }
}

package com.evshare.charger;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** HTTP response for a listing photo shown to its owner or an admin (not cached by shared caches). */
final class ChargerPhotoResponses {

    private ChargerPhotoResponses() {
    }

    static ResponseEntity<byte[]> of(ChargerListingService.Photo photo) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(photo.contentType()))
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .body(photo.content());
    }
}

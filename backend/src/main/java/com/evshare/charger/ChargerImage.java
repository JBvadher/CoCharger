package com.evshare.charger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Metadata of a listing photo ({@code charger_images}). The file itself is a re-encoded JPEG
 * without EXIF/GPS metadata (BR-PRIV-05) in {@link com.evshare.storage.FileStorage} under
 * {@link #storageKey}; the key is never returned by the API.
 */
@Entity
@Table(name = "charger_images")
class ChargerImage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "charger_id", nullable = false, updatable = false)
    private Long chargerId;

    @Column(name = "storage_key", nullable = false, updatable = false, length = 255)
    private String storageKey;

    @Column(name = "content_type", nullable = false, length = 64)
    private String contentType;

    @Column(name = "width_px", nullable = false)
    private int widthPx;

    @Column(name = "height_px", nullable = false)
    private int heightPx;

    @Column(name = "size_bytes", nullable = false)
    private int sizeBytes;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "is_cover", nullable = false)
    private boolean cover;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    protected ChargerImage() {
    }

    ChargerImage(long chargerId, String storageKey, String contentType, int widthPx, int heightPx, int sizeBytes,
                 int sortOrder, boolean cover) {
        this.chargerId = chargerId;
        this.storageKey = storageKey;
        this.contentType = contentType;
        this.widthPx = widthPx;
        this.heightPx = heightPx;
        this.sizeBytes = sizeBytes;
        this.sortOrder = sortOrder;
        this.cover = cover;
    }

    void setCover(boolean cover) {
        this.cover = cover;
    }

    Long getId() {
        return id;
    }

    Long getChargerId() {
        return chargerId;
    }

    String getStorageKey() {
        return storageKey;
    }

    String getContentType() {
        return contentType;
    }

    int getWidthPx() {
        return widthPx;
    }

    int getHeightPx() {
        return heightPx;
    }

    int getSizeBytes() {
        return sizeBytes;
    }

    int getSortOrder() {
        return sortOrder;
    }

    boolean isCover() {
        return cover;
    }

    Instant getCreatedAt() {
        return createdAt;
    }
}

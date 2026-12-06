package com.evshare.storage;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * File storage settings ({@code app.storage.*}). {@code dir} comes from {@code STORAGE_DIR}:
 * an absolute path, or a path relative to the backend's working directory. It must be outside
 * any web root (docs/architecture.md §9).
 */
@Validated
@ConfigurationProperties("app.storage")
public record StorageProperties(@NotBlank @DefaultValue("./data/uploads") String dir) {
}

package com.evshare.common.crypto;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Key for encrypting sensitive data at rest ({@code app.encryption.*}): payout account numbers
 * and host verification documents (NFR-08).
 *
 * @param dataKey           base64 AES-256 key (exactly 32 bytes) from {@code DATA_ENCRYPTION_KEY}. Required in prod.
 * @param allowEphemeralKey dev/test only: use a random key for this run when no key is set. Data
 *                          encrypted in an earlier run can then not be read back.
 */
@ConfigurationProperties("app.encryption")
public record EncryptionProperties(String dataKey, @DefaultValue("false") boolean allowEphemeralKey) {
}

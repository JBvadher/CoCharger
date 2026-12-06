package com.evshare.common.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM encryption of sensitive values at rest (NFR-08), using only the JDK.
 * <p>
 * Output format: {@code [1-byte format version][12-byte random IV][ciphertext + 16-byte tag]}.
 * The caller passes a {@code context} (for example {@code host_profiles.payout_account:42}) that
 * is bound as additional authenticated data, so a ciphertext copied to another row or file does
 * not decrypt.
 */
@Component
public class DataCipher {

    private static final Logger log = LoggerFactory.getLogger(DataCipher.class);
    static final int KEY_BYTES = 32;
    private static final byte FORMAT_V1 = 1;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    public DataCipher(EncryptionProperties properties) {
        this.key = new SecretKeySpec(resolveKey(properties), "AES");
    }

    public byte[] encrypt(byte[] plaintext, String context) {
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] sealed = cipher.doFinal(plaintext);
            return ByteBuffer.allocate(1 + IV_BYTES + sealed.length).put(FORMAT_V1).put(iv).put(sealed).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    /** @throws IllegalStateException when the data was changed, belongs to another context or another key */
    public byte[] decrypt(byte[] data, String context) {
        if (data == null || data.length < 1 + IV_BYTES + TAG_BITS / 8 || data[0] != FORMAT_V1) {
            throw new IllegalStateException("Unknown encrypted data format");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key,
                    new GCMParameterSpec(TAG_BITS, Arrays.copyOfRange(data, 1, 1 + IV_BYTES)));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(data, 1 + IV_BYTES, data.length - 1 - IV_BYTES);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Decryption failed (wrong key, context or modified data)", e);
        }
    }

    static byte[] resolveKey(EncryptionProperties properties) {
        String value = properties.dataKey();
        if (value == null || value.isBlank()) {
            if (!properties.allowEphemeralKey()) {
                throw new IllegalStateException(
                        "DATA_ENCRYPTION_KEY is required: a base64 value of exactly 32 random bytes (see .env.example).");
            }
            log.warn("DATA_ENCRYPTION_KEY is not set: using a random key for this run only (development). "
                    + "Payout numbers and verification documents saved now cannot be read after a restart.");
            byte[] bytes = new byte[KEY_BYTES];
            new SecureRandom().nextBytes(bytes);
            return bytes;
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(value.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("DATA_ENCRYPTION_KEY must be base64.", e);
        }
        if (bytes.length != KEY_BYTES) {
            throw new IllegalStateException("DATA_ENCRYPTION_KEY must decode to exactly 32 bytes (AES-256).");
        }
        return bytes;
    }
}

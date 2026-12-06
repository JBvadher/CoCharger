package com.evshare.host;

import com.evshare.common.crypto.DataCipher;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.storage.FileStorage;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Private, encrypted storage of host verification documents. The content type is detected from
 * the file's first bytes (PDF, JPEG, PNG only), never from the client's file name or header. Files
 * are written under a random key, encrypted with AES-256-GCM bound to that key, and removed
 * again if the database transaction rolls back. Deletions happen only after commit.
 */
@Component
class VerificationDocuments {

    static final String PDF = "application/pdf";
    static final String JPEG = "image/jpeg";
    static final String PNG = "image/png";

    private static final Map<String, byte[]> SIGNATURES = Map.of(
            PDF, new byte[] {'%', 'P', 'D', 'F', '-'},
            JPEG, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF},
            PNG, new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});

    private final FileStorage storage;
    private final DataCipher cipher;
    private final HostProperties properties;

    VerificationDocuments(FileStorage storage, DataCipher cipher, HostProperties properties) {
        this.storage = storage;
        this.cipher = cipher;
        this.properties = properties;
    }

    /** Validates and stores the file; returns its storage key and detected content type. */
    Stored store(long hostProfileId, byte[] content) {
        if (content == null || content.length == 0) {
            throw ApiException.invalidField("file", "REQUIRED", "Choose a file to upload.");
        }
        if (content.length > properties.maxDocumentBytes()) {
            throw new ApiException(ErrorCode.PAYLOAD_TOO_LARGE, ErrorCode.PAYLOAD_TOO_LARGE.defaultMessage(),
                    Map.of("maxBytes", properties.maxDocumentBytes()));
        }
        String contentType = detect(content);
        if (contentType == null) {
            throw ApiException.invalidField("file", "INVALID_DOCUMENT_FILE", "Upload a PDF, JPEG or PNG file.");
        }
        String key = "private/host-verifications/" + hostProfileId + "/" + UUID.randomUUID() + ".bin";
        storage.save(key, cipher.encrypt(content, context(key)));
        onRollback(() -> storage.delete(key));
        return new Stored(key, contentType);
    }

    byte[] read(String key) {
        return cipher.decrypt(storage.read(key), context(key));
    }

    void deleteAfterCommit(String key) {
        if (key == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    storage.delete(key);
                }
            });
        } else {
            storage.delete(key);
        }
    }

    static String detect(byte[] content) {
        for (Map.Entry<String, byte[]> entry : SIGNATURES.entrySet()) {
            byte[] signature = entry.getValue();
            if (content.length >= signature.length
                    && Arrays.equals(Arrays.copyOf(content, signature.length), signature)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private static String context(String key) {
        return "host_verifications:" + key;
    }

    private static void onRollback(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        action.run();
                    }
                }
            });
        }
    }

    record Stored(String key, String contentType) {
    }
}

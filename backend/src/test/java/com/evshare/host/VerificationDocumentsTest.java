package com.evshare.host;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evshare.common.crypto.DataCipher;
import com.evshare.common.crypto.EncryptionProperties;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.storage.FileStorage;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class VerificationDocumentsTest {

    static final byte[] PDF = "%PDF-1.7 test".getBytes(StandardCharsets.US_ASCII);

    final Map<String, byte[]> files = new HashMap<>();
    final FileStorage storage = new FileStorage() {
        @Override
        public void save(String key, byte[] content) {
            files.put(key, content);
        }

        @Override
        public byte[] read(String key) {
            return files.get(key);
        }

        @Override
        public void delete(String key) {
            files.remove(key);
        }
    };
    final DataCipher cipher = new DataCipher(new EncryptionProperties(null, true));
    final VerificationDocuments documents = new VerificationDocuments(storage, cipher,
            new HostProperties("2026-12-01", 1024));

    @Test
    void detectsTypeFromContentOnly() {
        assertThat(VerificationDocuments.detect(PDF)).isEqualTo("application/pdf");
        assertThat(VerificationDocuments.detect(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}))
                .isEqualTo("image/jpeg");
        assertThat(VerificationDocuments.detect(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'}))
                .isEqualTo("image/png");
        assertThat(VerificationDocuments.detect("<html><script>".getBytes(StandardCharsets.US_ASCII))).isNull();
        assertThat(VerificationDocuments.detect(new byte[] {'%', 'P'})).isNull();
    }

    @Test
    void storesEncryptedUnderARandomKeyAndReadsBack() {
        VerificationDocuments.Stored stored = documents.store(42, PDF);
        assertThat(stored.key()).matches("private/host-verifications/42/[0-9a-f-]{36}\\.bin");
        assertThat(stored.contentType()).isEqualTo("application/pdf");
        assertThat(new String(files.get(stored.key()), StandardCharsets.ISO_8859_1)).doesNotContain("%PDF");
        assertThat(documents.read(stored.key())).isEqualTo(PDF);
        documents.deleteAfterCommit(stored.key()); // no transaction: deleted at once
        assertThat(files).isEmpty();
    }

    @Test
    void rejectsEmptyOversizedAndUnknownFiles() {
        assertThatThrownBy(() -> documents.store(1, new byte[0])).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.fieldErrors().get(0).code()).isEqualTo("REQUIRED"));
        byte[] big = new byte[1025];
        System.arraycopy(PDF, 0, big, 0, PDF.length);
        assertThatThrownBy(() -> documents.store(1, big)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.PAYLOAD_TOO_LARGE));
        assertThatThrownBy(() -> documents.store(1, "MZ executable".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.fieldErrors().get(0).code()).isEqualTo("INVALID_DOCUMENT_FILE"));
        assertThat(files).isEmpty();
    }
}

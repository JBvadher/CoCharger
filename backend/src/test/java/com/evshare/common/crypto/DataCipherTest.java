package com.evshare.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class DataCipherTest {

    static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    final DataCipher cipher = new DataCipher(new EncryptionProperties(KEY, false));

    @Test
    void roundTripsAndUsesARandomIv() {
        byte[] plain = "123456789012".getBytes(StandardCharsets.US_ASCII);
        byte[] first = cipher.encrypt(plain, "ctx:1");
        byte[] second = cipher.encrypt(plain, "ctx:1");
        assertThat(first).isNotEqualTo(second);
        assertThat(new String(first, StandardCharsets.ISO_8859_1)).doesNotContain("123456789012");
        assertThat(cipher.decrypt(first, "ctx:1")).isEqualTo(plain);
    }

    @Test
    void ciphertextIsBoundToItsContextAndKey() {
        byte[] sealed = cipher.encrypt(new byte[] {1, 2, 3}, "ctx:1");
        assertThatThrownBy(() -> cipher.decrypt(sealed, "ctx:2")).isInstanceOf(IllegalStateException.class);
        byte[] otherKey = new byte[32];
        otherKey[0] = 1;
        DataCipher other = new DataCipher(new EncryptionProperties(Base64.getEncoder().encodeToString(otherKey), false));
        assertThatThrownBy(() -> other.decrypt(sealed, "ctx:1")).isInstanceOf(IllegalStateException.class);
        sealed[sealed.length - 1] ^= 1;
        assertThatThrownBy(() -> cipher.decrypt(sealed, "ctx:1")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void keyIsRequiredUnlessEphemeralKeysAreAllowed() {
        assertThatThrownBy(() -> new DataCipher(new EncryptionProperties("", false)))
                .hasMessageContaining("DATA_ENCRYPTION_KEY is required");
        assertThatThrownBy(() -> new DataCipher(new EncryptionProperties(
                Base64.getEncoder().encodeToString(new byte[16]), false))).hasMessageContaining("32 bytes");
        assertThatThrownBy(() -> new DataCipher(new EncryptionProperties("not base64!", false)))
                .hasMessageContaining("base64");
        DataCipher ephemeral = new DataCipher(new EncryptionProperties(null, true));
        assertThat(ephemeral.decrypt(ephemeral.encrypt(new byte[] {7}, "x"), "x")).containsExactly(7);
    }
}

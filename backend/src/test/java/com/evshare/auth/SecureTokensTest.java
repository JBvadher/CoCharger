package com.evshare.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SecureTokensTest {

    @Test
    void tokensAreUrlSafe256BitValuesAndUnique() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            String token = SecureTokens.newToken();
            assertThat(token).hasSize(43).matches("[A-Za-z0-9_-]+");
            assertThat(SecureTokens.looksValid(token)).isTrue();
            assertThat(seen.add(token)).isTrue();
        }
    }

    @Test
    void hashIsLowerCaseHexSha256AndNotTheToken() {
        String token = SecureTokens.newToken();
        String hash = SecureTokens.hash(token);
        assertThat(hash).hasSize(64).matches("[0-9a-f]+").isEqualTo(SecureTokens.hash(token)).isNotEqualTo(token);
        // Known vector: SHA-256("abc")
        assertThat(SecureTokens.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void malformedTokensAreRejectedBeforeLookup() {
        assertThat(SecureTokens.looksValid(null)).isFalse();
        assertThat(SecureTokens.looksValid("short")).isFalse();
        assertThat(SecureTokens.looksValid("x".repeat(42) + "=")).isFalse();
    }
}

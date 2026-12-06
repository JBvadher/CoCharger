package com.evshare.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RequestIdFilterTest {

    @Test
    void reusesValidClientRequestId() {
        assertThat(RequestIdFilter.resolve("abc-123")).isEqualTo("abc-123");
    }

    @Test
    void generatesIdWhenMissingOrInvalid() {
        assertThat(RequestIdFilter.resolve(null)).matches("[a-f0-9]{16}");
        assertThat(RequestIdFilter.resolve("bad id; drop")).matches("[a-f0-9]{16}");
        assertThat(RequestIdFilter.resolve("x".repeat(65))).matches("[a-f0-9]{16}");
    }
}

package com.evshare.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import tools.jackson.databind.json.JsonMapper;

class PageResponseTest {

    @Test
    void mapsPageMetadataAndItems() {
        var page = new PageImpl<>(List.of(1, 2), PageRequest.of(1, 2), 5);

        PageResponse<String> response = PageResponse.from(page, i -> "item-" + i);

        assertThat(response.items()).containsExactly("item-1", "item-2");
        assertThat(response.page()).isEqualTo(1);
        assertThat(response.size()).isEqualTo(2);
        assertThat(response.totalItems()).isEqualTo(5);
        assertThat(response.totalPages()).isEqualTo(3);
    }

    @Test
    void serialisesWithConventionFieldNames() {
        var response = PageResponse.from(new PageImpl<>(List.of("a"), PageRequest.of(0, 20), 1));

        String json = JsonMapper.builder().build().writeValueAsString(response);

        assertThat(json).isEqualTo("{\"items\":[\"a\"],\"page\":0,\"size\":20,\"totalItems\":1,\"totalPages\":1}");
    }
}

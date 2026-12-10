package com.example.elibrary.common.web;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PageResponseTest {

    @Test
    void shouldRoundUpTotalPagesWhenTotalElementsIsNotAMultipleOfSize() {
        PageResponse<String> response = PageResponse.of(List.of("a", "b"), 0, 20, 45);

        assertThat(response.totalPages()).isEqualTo(3);
    }

    @Test
    void shouldReportZeroTotalPagesWhenThereAreNoElements() {
        PageResponse<String> response = PageResponse.of(List.of(), 0, 20, 0);

        assertThat(response.totalPages()).isZero();
        assertThat(response.content()).isEmpty();
    }

    @Test
    void shouldNotAddAnExtraPageWhenTotalElementsIsAMultipleOfSize() {
        PageResponse<String> response = PageResponse.of(List.of("a"), 1, 20, 40);

        assertThat(response.totalPages()).isEqualTo(2);
    }

    @Test
    void shouldCarryContentAndPagingMetadataThroughUnchanged() {
        List<String> content = List.of("a", "b", "c");

        PageResponse<String> response = PageResponse.of(content, 2, 3, 9);

        assertThat(response.content()).isSameAs(content);
        assertThat(response.page()).isEqualTo(2);
        assertThat(response.size()).isEqualTo(3);
        assertThat(response.totalElements()).isEqualTo(9);
        assertThat(response.totalPages()).isEqualTo(3);
    }
}

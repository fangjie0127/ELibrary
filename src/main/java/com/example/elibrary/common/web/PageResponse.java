package com.example.elibrary.common.web;

import java.util.List;

/**
 * Transport shape for a page of results. Kept separate from any persistence concept: the API only
 * needs these five fields, so callers build it from whatever they have.
 *
 * @param content       the items on this page, referenced as-is (never copied)
 * @param page          zero-based index of this page
 * @param size          page size requested by the caller; must be at least 1
 * @param totalElements total number of matching items across all pages
 * @param totalPages    number of pages implied by {@code totalElements} and {@code size}
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    /**
     * Builds a page response, deriving {@code totalPages} by rounding up.
     *
     * <p>{@code size} is assumed to be at least 1: the only caller is the catalogue query service,
     * which rejects a smaller size before building a page, so no defensive branch is kept here.
     */
    public static <T> PageResponse<T> of(List<T> content, int page, int size, long totalElements) {
        int totalPages = (int) ((totalElements + size - 1) / size);
        return new PageResponse<>(content, page, size, totalElements, totalPages);
    }
}

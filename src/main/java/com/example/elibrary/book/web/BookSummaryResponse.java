package com.example.elibrary.book.web;

import java.util.UUID;

import com.example.elibrary.book.domain.Book;

/**
 * One row of the catalogue listing.
 *
 * <p>Deliberately narrower than {@link BookDetailResponse}: the list endpoint is the hot path and
 * clients do not need a description or the per-copy breakdown to render a result row. Keeping the
 * two shapes distinct also means the detail response has something real to add.
 */
public record BookSummaryResponse(UUID id,
                                  String title,
                                  String author,
                                  String isbn,
                                  String category,
                                  int publishedYear,
                                  int totalCopies,
                                  int availableCopies) {

    /**
     * Copy counts are read from the aggregate, never stored here: availability has exactly one
     * source of truth (see {@code docs/adr/0001}).
     */
    public static BookSummaryResponse from(Book book) {
        return new BookSummaryResponse(book.id(), book.title(), book.author(), book.isbn(),
                book.category(), book.publishedYear(), book.totalCopies(), book.availableCopies());
    }
}

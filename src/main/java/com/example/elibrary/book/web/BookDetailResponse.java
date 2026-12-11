package com.example.elibrary.book.web;

import java.util.List;
import java.util.UUID;

import com.example.elibrary.book.domain.Book;

/**
 * The detail view of one book: everything a summary has, plus the description and the state of
 * every copy.
 *
 * <p>The summary fields are repeated rather than nested, so the JSON stays flat and a client can
 * reuse the same field names for both responses.
 */
public record BookDetailResponse(UUID id,
                                 String title,
                                 String author,
                                 String isbn,
                                 String category,
                                 int publishedYear,
                                 int totalCopies,
                                 int availableCopies,
                                 String description,
                                 List<CopyResponse> copies) {

    public static BookDetailResponse from(Book book) {
        List<CopyResponse> copies = book.copies().stream()
                .map(CopyResponse::from)
                .toList();
        return new BookDetailResponse(book.id(), book.title(), book.author(), book.isbn(),
                book.category(), book.publishedYear(), book.totalCopies(), book.availableCopies(),
                book.description(), copies);
    }
}

package com.example.elibrary.book.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read and write access to the catalogue.
 *
 * <p>Only the queries the library actually performs are declared. "Everything" is expressed as
 * {@code keyword == null} rather than a second method, so there is one filtering rule instead of
 * two that could drift apart.
 */
public interface BookRepository {

    /**
     * @return the book stored under this id, or empty when there is none
     */
    Optional<Book> findById(UUID id);

    /**
     * Returns one page of books whose title, author or ISBN contains the keyword.
     *
     * <p>Results are ordered by title (case-insensitive) with the id as a tie-breaker. The order is
     * total, so the same call always returns the same sequence and consecutive pages neither
     * overlap nor skip a book.
     *
     * @param keyword matched case-insensitively as a substring; {@code null} or blank means no
     *                filter at all
     * @param page    zero-based page index
     * @param size    number of books per page, at least 1
     * @throws IllegalArgumentException when {@code page} is negative or {@code size} is below 1
     */
    List<Book> search(String keyword, int page, int size);

    /**
     * Number of books {@link #search(String, int, int)} considers for the same keyword.
     *
     * <p>Both methods share one matching predicate, so a page's content and the reported total can
     * never disagree.
     */
    long countMatching(String keyword);

    /**
     * Stores the book, replacing any earlier entry stored under the same id.
     *
     * <p>This is the only way a change reaches storage: the whole aggregate is written, copy statuses
     * included, and implementations hand out detached instances rather than live references. A
     * caller that mutates a book and does not save it therefore loses the change — deliberately, so
     * the in-memory store behaves like the SQL store it will be replaced by.
     */
    void save(Book book);
}

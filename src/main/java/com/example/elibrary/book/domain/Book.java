package com.example.elibrary.book.domain;

import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * Aggregate root for a title in the catalogue.
 *
 * <p>A book owns its copies, and availability is derived from their status on every read rather
 * than stored: there is exactly one source of truth for "can this be lent", and it cannot drift
 * away from the copies themselves (see {@code docs/adr/0001}).
 */
public final class Book {

    private final UUID id;
    private final String title;
    private final String author;
    private final String isbn;
    private final String category;
    private final int publishedYear;
    private final String description;
    private final List<BookCopy> copies;

    public Book(UUID id,
                String title,
                String author,
                String isbn,
                String category,
                int publishedYear,
                String description,
                int copyCount) {
        this(id, title, author, isbn, category, publishedYear, description,
                IntStream.rangeClosed(1, copyCount).mapToObj(BookCopy::new).toList());
    }

    private Book(UUID id,
                 String title,
                 String author,
                 String isbn,
                 String category,
                 int publishedYear,
                 String description,
                 List<BookCopy> copies) {
        if (copies.isEmpty()) {
            throw new IllegalArgumentException("A book needs at least one copy");
        }
        this.id = Objects.requireNonNull(id, "id");
        this.title = Objects.requireNonNull(title, "title");
        this.author = Objects.requireNonNull(author, "author");
        this.isbn = Objects.requireNonNull(isbn, "isbn");
        this.category = Objects.requireNonNull(category, "category");
        this.publishedYear = publishedYear;
        this.description = description;
        this.copies = List.copyOf(copies);
    }

    /**
     * Detached deep copy: same identity and metadata, its own copy objects with the same status.
     *
     * <p>Repositories store and return these, so the in-memory implementation behaves like a
     * database — a change is only visible once it has been saved. Without that, a forgotten
     * {@code save} stays invisible here and surfaces only after the switch to SQL.
     */
    public Book copy() {
        return new Book(id, title, author, isbn, category, publishedYear, description,
                copies.stream().map(BookCopy::copy).toList());
    }

    /**
     * Lends the available copy with the lowest {@code copyNo} and marks it on loan.
     *
     * @throws LibraryException with {@link ErrorCode#BOOK_NOT_AVAILABLE} when every copy is out
     */
    public BookCopy lendCopy() {
        BookCopy copy = copies.stream()
                .filter(BookCopy::isAvailable)
                .min(Comparator.comparingInt(BookCopy::copyNo))
                .orElseThrow(() -> new LibraryException(ErrorCode.BOOK_NOT_AVAILABLE));
        copy.markOnLoan();
        return copy;
    }

    /**
     * Returns the given copy to the shelf.
     *
     * @throws IllegalArgumentException when the id does not belong to this book — that is a
     *                                  programming error, not a business conflict
     */
    public void returnCopy(UUID copyId) {
        BookCopy copy = copies.stream()
                .filter(candidate -> candidate.id().equals(copyId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown copy of book " + id + ": " + copyId));
        copy.markAvailable();
    }

    public int totalCopies() {
        return copies.size();
    }

    public int availableCopies() {
        return (int) copies.stream().filter(BookCopy::isAvailable).count();
    }

    /**
     * Read-only snapshot of the copies. The returned list cannot be used to add or remove copies,
     * and status changes still have to go through this aggregate.
     */
    public List<BookCopy> copies() {
        return copies;
    }

    public UUID id() {
        return id;
    }

    public String title() {
        return title;
    }

    public String author() {
        return author;
    }

    public String isbn() {
        return isbn;
    }

    public String category() {
        return category;
    }

    public int publishedYear() {
        return publishedYear;
    }

    public String description() {
        return description;
    }
}

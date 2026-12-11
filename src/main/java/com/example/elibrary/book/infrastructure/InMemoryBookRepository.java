package com.example.elibrary.book.infrastructure;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.book.domain.BookRepository;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Process-memory catalogue. Data is lost on restart, which is the intended scope of this service.
 *
 * <p>{@link Component} rather than {@code @Repository}: that stereotype exists to translate
 * persistence exceptions, and there is no persistence here — using it would only suggest otherwise.
 *
 * <p>Stores and returns {@link Book#copy() detached copies}, never the caller's instance. A database
 * cannot give a caller a live object either, so this keeps the in-memory implementation honest: a
 * mutation that was not followed by {@link #save(Book)} simply does not exist. Thread safety comes
 * from {@link ConcurrentHashMap} alone; the cross-aggregate atomicity of borrowing and returning
 * belongs to the application services (see {@code docs/adr/0002}).
 */
@Component
public final class InMemoryBookRepository implements BookRepository {

    private static final Comparator<Book> ORDER = Comparator
            .comparing((Book book) -> book.title().toLowerCase(Locale.ROOT))
            .thenComparing(Book::id);

    private final ConcurrentHashMap<UUID, Book> books = new ConcurrentHashMap<>();

    @Override
    public Optional<Book> findById(UUID id) {
        return Optional.ofNullable(books.get(id)).map(Book::copy);
    }

    @Override
    public List<Book> search(String keyword, int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("page must not be negative: " + page);
        }
        if (size < 1) {
            throw new IllegalArgumentException("size must be at least 1: " + size);
        }
        String normalized = normalize(keyword);
        List<Book> matching = books.values().stream()
                .filter(book -> matches(book, normalized))
                .sorted(ORDER)
                .toList();
        long total = matching.size();
        long offset = (long) page * size;
        if (offset >= total) {
            return List.of();
        }
        return matching.subList((int) offset, (int) Math.min(offset + size, total)).stream()
                .map(Book::copy)
                .toList();
    }

    @Override
    public long countMatching(String keyword) {
        String normalized = normalize(keyword);
        return books.values().stream()
                .filter(book -> matches(book, normalized))
                .count();
    }

    @Override
    public void save(Book book) {
        books.put(Objects.requireNonNull(book, "book").id(), book.copy());
    }

    /**
     * Folds a raw keyword into the form {@link #matches(Book, String)} expects.
     *
     * <p>{@code Locale.ROOT} is explicit on purpose: the no-argument {@code toLowerCase()} folds
     * against the default locale, which turns {@code I} into a dotless {@code ı} under a Turkish
     * locale and would make the same keyword match different books on different machines.
     *
     * @return {@code null} when the keyword does not filter, otherwise a stripped lower-case copy
     */
    private static String normalize(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return keyword.strip().toLowerCase(Locale.ROOT);
    }

    private static boolean matches(Book book, String normalizedKeyword) {
        if (normalizedKeyword == null) {
            return true;
        }
        return contains(book.title(), normalizedKeyword)
                || contains(book.author(), normalizedKeyword)
                || contains(book.isbn(), normalizedKeyword);
    }

    private static boolean contains(String value, String normalizedKeyword) {
        return value.toLowerCase(Locale.ROOT).contains(normalizedKeyword);
    }
}

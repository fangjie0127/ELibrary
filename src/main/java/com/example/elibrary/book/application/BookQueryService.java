package com.example.elibrary.book.application;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.book.domain.BookRepository;
import com.example.elibrary.book.web.BookDetailResponse;
import com.example.elibrary.book.web.BookSummaryResponse;
import com.example.elibrary.common.LibraryProperties;
import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;
import com.example.elibrary.common.web.PageResponse;

/**
 * Read-side application service for the catalogue.
 *
 * <p>It exists to keep two concerns out of the controller: turning optional request parameters into
 * a valid page window, and turning aggregates into transport DTOs. Both are decisions with rules
 * (a default size, a hard cap, a 404 when the id is unknown), and rules belong in a layer that can
 * be tested without a servlet container.
 */
@Service
public final class BookQueryService {

    private final BookRepository books;
    private final int defaultPageSize;
    private final int maxPageSize;

    public BookQueryService(BookRepository books, LibraryProperties properties) {
        this.books = books;
        this.defaultPageSize = properties.page().defaultSize();
        this.maxPageSize = properties.page().maxSize();
    }

    /**
     * Returns one page of matching books together with the paging metadata.
     *
     * @param keyword matched by the repository against title, author and ISBN; {@code null} or
     *                blank means no filter
     * @param page    zero-based page index; {@code null} means the first page
     * @param size    page size; {@code null} means {@code library.page.default-size}
     * @throws LibraryException with {@link ErrorCode#VALIDATION_FAILED} when {@code page} is negative
     *                          or {@code size} is outside {@code 1..library.page.max-size}
     */
    public PageResponse<BookSummaryResponse> search(String keyword, Integer page, Integer size) {
        int resolvedPage = resolvePage(page);
        int resolvedSize = resolveSize(size);
        List<BookSummaryResponse> content = books.search(keyword, resolvedPage, resolvedSize).stream()
                .map(BookSummaryResponse::from)
                .toList();
        long total = books.countMatching(keyword);
        return PageResponse.of(content, resolvedPage, resolvedSize, total);
    }

    /**
     * @throws LibraryException with {@link ErrorCode#BOOK_NOT_FOUND} when no book has this id
     */
    public BookDetailResponse findById(UUID bookId) {
        Book book = books.findById(bookId)
                .orElseThrow(() -> new LibraryException(ErrorCode.BOOK_NOT_FOUND));
        return BookDetailResponse.from(book);
    }

    private static int resolvePage(Integer page) {
        if (page == null) {
            return 0;
        }
        if (page < 0) {
            throw new LibraryException(ErrorCode.VALIDATION_FAILED);
        }
        return page;
    }

    private int resolveSize(Integer size) {
        if (size == null) {
            return defaultPageSize;
        }
        if (size < 1 || size > maxPageSize) {
            throw new LibraryException(ErrorCode.VALIDATION_FAILED);
        }
        return size;
    }
}

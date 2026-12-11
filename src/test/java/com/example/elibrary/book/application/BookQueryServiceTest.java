package com.example.elibrary.book.application;

import java.time.Period;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.book.infrastructure.InMemoryBookRepository;
import com.example.elibrary.book.web.BookDetailResponse;
import com.example.elibrary.book.web.BookSummaryResponse;
import com.example.elibrary.common.LibraryProperties;
import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;
import com.example.elibrary.common.web.PageResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rules that belong to the service rather than the HTTP layer: parameter defaults, the page-size
 * cap, and the translation of a missing book into {@link ErrorCode#BOOK_NOT_FOUND}.
 */
class BookQueryServiceTest {

    private final InMemoryBookRepository repository = new InMemoryBookRepository();
    private BookQueryService service;

    @BeforeEach
    void setUp() {
        service = new BookQueryService(repository, properties(20, 100));
        repository.save(book("Clean Code", "Robert C. Martin", 3));
        repository.save(book("Refactoring", "Martin Fowler", 2));
        repository.save(book("Sapiens", "Yuval Noah Harari", 1));
    }

    @Test
    void shouldUseFirstPageAndTwentyItemsWhenPagingOmitted() {
        PageResponse<BookSummaryResponse> page = service.search(null, null, null);

        assertThat(page.page()).isZero();
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.totalElements()).isEqualTo(3);
        assertThat(page.totalPages()).isEqualTo(1);
    }

    @Test
    void shouldUseConfiguredDefaultSizeWhenPagingOmitted() {
        BookQueryService configured = new BookQueryService(repository, properties(3, 100));

        assertThat(configured.search(null, null, null).size()).isEqualTo(3);
    }

    @Test
    void shouldRejectSizeAboveConfiguredMaxWhenSearching() {
        BookQueryService configured = new BookQueryService(repository, properties(2, 2));

        assertThatThrownBy(() -> configured.search(null, 0, 3))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void shouldRejectNegativePageWhenSearching() {
        assertThatThrownBy(() -> service.search(null, -1, 20))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void shouldRejectSizeBelowOneWhenSearching() {
        assertThatThrownBy(() -> service.search(null, 0, 0))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void shouldRejectSizeAboveHundredWhenSearching() {
        assertThatThrownBy(() -> service.search(null, 0, 101))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void shouldReportTotalElementsAcrossPagesWhenSearching() {
        PageResponse<BookSummaryResponse> first = service.search(null, 0, 2);
        PageResponse<BookSummaryResponse> second = service.search(null, 1, 2);

        assertThat(first.content()).hasSize(2);
        assertThat(second.content()).hasSize(1);
        assertThat(first.totalElements()).isEqualTo(3);
        assertThat(first.totalPages()).isEqualTo(2);
    }

    @Test
    void shouldMapAllFieldsWhenReadingSummary() {
        Book book = book("Effective Java", "Joshua Bloch", 3);
        repository.save(book);

        BookSummaryResponse summary = service.search("Effective Java", 0, 20).content().get(0);

        assertThat(summary.id()).isEqualTo(book.id());
        assertThat(summary.title()).isEqualTo("Effective Java");
        assertThat(summary.author()).isEqualTo("Joshua Bloch");
        assertThat(summary.totalCopies()).isEqualTo(3);
        assertThat(summary.availableCopies()).isEqualTo(3);
    }

    @Test
    void shouldIncludeCopiesWithStatusWhenReadingDetail() {
        Book book = book("Domain-Driven Design", "Eric Evans", 2);
        book.lendCopy();
        repository.save(book);

        BookDetailResponse detail = service.findById(book.id());

        assertThat(detail.description()).isEqualTo("A test book.");
        assertThat(detail.copies()).hasSize(2);
        assertThat(detail.copies()).extracting(copy -> copy.status())
                .containsExactly("ON_LOAN", "AVAILABLE");
        assertThat(detail.availableCopies()).isEqualTo(1);
    }

    @Test
    void shouldThrowBookNotFoundWhenIdIsUnknown() {
        assertThatThrownBy(() -> service.findById(UUID.randomUUID()))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.BOOK_NOT_FOUND));
    }

    private static Book book(String title, String author, int copyCount) {
        return new Book(UUID.randomUUID(), title, author, "9780000000000", "Software", 2020,
                "A test book.", copyCount);
    }

    private static LibraryProperties properties(int defaultSize, int maxSize) {
        return new LibraryProperties(
                new LibraryProperties.Loan(5, Period.ofDays(14)),
                new LibraryProperties.Page(defaultSize, maxSize));
    }
}

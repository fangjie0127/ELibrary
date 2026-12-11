package com.example.elibrary.loan.application;

import java.time.Clock;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.book.infrastructure.InMemoryBookRepository;
import com.example.elibrary.common.LibraryProperties;
import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;
import com.example.elibrary.loan.infrastructure.InMemoryLoanRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The order of {@code BorrowRule}s is part of the contract, not an implementation detail: a caller
 * that gets a specific code must keep getting it after a rule is added (see
 * {@code docs/adr/0004}). This test pins the one case where two rules reject at once.
 */
class BorrowRuleOrderTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T09:00:00Z"), ZoneOffset.UTC);
    private static final int MAX_ACTIVE = 5;
    private static final String MEMBER = "member-1";

    private final InMemoryBookRepository books = new InMemoryBookRepository();
    private final InMemoryLoanRepository loans = new InMemoryLoanRepository();

    @Test
    void shouldReportLimitBeforeDuplicateWhenBothRulesWouldReject() {
        LoanService service = new LoanService(books, loans,
                new LibraryProperties(new LibraryProperties.Loan(MAX_ACTIVE, Period.ofDays(14)),
                        new LibraryProperties.Page(20, 100)), CLOCK);

        Book first = book("First");
        service.borrow(first.id(), MEMBER);
        for (int i = 1; i < MAX_ACTIVE; i++) {
            service.borrow(book("Other " + i).id(), MEMBER);
        }

        // The member is now at the limit AND already holds this book: two rules reject.
        assertThatThrownBy(() -> service.borrow(first.id(), MEMBER))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.LOAN_LIMIT_REACHED));
    }

    private Book book(String title) {
        Book book = new Book(UUID.randomUUID(), title, "Some Author", "9780000000000", "Software",
                2020, "A test book.", 1);
        books.save(book);
        return book;
    }
}

package com.example.elibrary.loan.domain;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.book.domain.BookCopy;
import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoanTest {

    private static final Instant NOW = Instant.parse("2026-01-01T09:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final Duration LOAN_PERIOD = Duration.ofDays(14);
    private static final String MEMBER_ID = "member-1";

    @Test
    void shouldStartActiveWithDueDateDerivedFromBorrowInstant() {
        Loan loan = activeLoan();

        assertThat(loan.status()).isEqualTo(LoanStatus.ACTIVE);
        assertThat(loan.borrowedAt()).isEqualTo(NOW);
        assertThat(loan.dueAt()).isEqualTo(NOW.plus(LOAN_PERIOD));
        assertThat(loan.returnedAt()).isNull();
    }

    @Test
    void shouldRecordBorrowedCopyAndMember() {
        Book book = bookWith(2);
        BookCopy copy = book.lendCopy();

        Loan loan = Loan.create(book, copy, MEMBER_ID, CLOCK, LOAN_PERIOD);

        assertThat(loan.bookId()).isEqualTo(book.id());
        assertThat(loan.copyId()).isEqualTo(copy.id());
        assertThat(loan.copyNo()).isEqualTo(copy.copyNo());
        assertThat(loan.memberId()).isEqualTo(MEMBER_ID);
    }

    @Test
    void shouldMarkReturnedAndStampReturnedAtWhenReturned() {
        Loan loan = activeLoan();
        Instant returnedAt = NOW.plus(Duration.ofDays(3));

        loan.returnCopy(returnedAt);

        assertThat(loan.status()).isEqualTo(LoanStatus.RETURNED);
        assertThat(loan.returnedAt()).isEqualTo(returnedAt);
    }

    @Test
    void shouldRejectSecondReturnWhenAlreadyReturned() {
        Loan loan = activeLoan();
        Instant firstReturn = NOW.plus(Duration.ofDays(3));
        loan.returnCopy(firstReturn);

        assertThatThrownBy(() -> loan.returnCopy(NOW.plus(Duration.ofDays(4))))
                .isInstanceOfSatisfying(LibraryException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.LOAN_ALREADY_RETURNED));
        assertThat(loan.status()).isEqualTo(LoanStatus.RETURNED);
        assertThat(loan.returnedAt()).isEqualTo(firstReturn);
    }

    private static Loan activeLoan() {
        Book book = bookWith(1);
        return Loan.create(book, book.lendCopy(), MEMBER_ID, CLOCK, LOAN_PERIOD);
    }

    private static Book bookWith(int copyCount) {
        return new Book(UUID.randomUUID(), "Clean Code", "Robert C. Martin", "9780132350884", "Software", 2008,
                "A handbook of agile software craftsmanship.", copyCount);
    }
}

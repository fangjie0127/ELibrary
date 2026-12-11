package com.example.elibrary.loan.web;

import java.time.Instant;
import java.util.UUID;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.loan.domain.Loan;

/**
 * One row of the caller's current loans.
 *
 * <p>{@code title} and {@code author} are filled from the book on read rather than stored on the
 * loan, so the catalogue stays the only place a title lives. {@code memberId} is omitted: the caller
 * can only see their own loans, so echoing it back adds nothing.
 */
public record ActiveLoanResponse(UUID loanId,
                                 UUID bookId,
                                 String title,
                                 String author,
                                 int copyNo,
                                 Instant borrowedAt,
                                 Instant dueAt) {

    public static ActiveLoanResponse of(Loan loan, Book book) {
        return new ActiveLoanResponse(loan.id(), loan.bookId(), book.title(), book.author(),
                loan.copyNo(), loan.borrowedAt(), loan.dueAt());
    }
}

package com.example.elibrary.loan.web;

import java.time.Instant;
import java.util.UUID;

import com.example.elibrary.loan.domain.Loan;

/**
 * What the caller gets back after a successful borrow: which loan was opened, which physical copy
 * they walked away with, and when it is due.
 *
 * <p>{@code returnedAt} and the status are absent on purpose — a brand-new loan is always active, and
 * echoing that would only invite clients to branch on a value that cannot vary.
 */
public record BorrowResponse(UUID loanId,
                             UUID bookId,
                             UUID copyId,
                             int copyNo,
                             Instant borrowedAt,
                             Instant dueAt) {

    public static BorrowResponse from(Loan loan) {
        return new BorrowResponse(loan.id(), loan.bookId(), loan.copyId(), loan.copyNo(),
                loan.borrowedAt(), loan.dueAt());
    }
}

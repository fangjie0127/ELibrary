package com.example.elibrary.loan.web;

import java.time.Instant;
import java.util.UUID;

import com.example.elibrary.loan.domain.Loan;

/**
 * The state of a loan after an action, returned by the return endpoint.
 *
 * <p>Unlike {@link BorrowResponse} this includes {@code memberId}, {@code returnedAt} and
 * {@code status}: the caller has just changed the loan's lifecycle, so the fields that describe that
 * lifecycle are the useful part of the answer.
 */
public record LoanResponse(UUID loanId,
                           UUID bookId,
                           UUID copyId,
                           int copyNo,
                           String memberId,
                           Instant borrowedAt,
                           Instant dueAt,
                           Instant returnedAt,
                           String status) {

    public static LoanResponse from(Loan loan) {
        return new LoanResponse(loan.id(), loan.bookId(), loan.copyId(), loan.copyNo(),
                loan.memberId(), loan.borrowedAt(), loan.dueAt(), loan.returnedAt(),
                loan.status().name());
    }
}

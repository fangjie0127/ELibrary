package com.example.elibrary.loan.web;

import java.util.List;

/**
 * The caller's current loans.
 *
 * <p>Wrapped in an object rather than returned as a bare array so a field can be added later
 * (paging metadata, a count) without breaking clients. The array itself is copied defensively; the
 * rows are immutable records, so a shallow copy is enough.
 *
 * @param loans active loans, most recently borrowed first
 */
public record ActiveLoansResponse(List<ActiveLoanResponse> loans) {

    public static ActiveLoansResponse of(List<ActiveLoanResponse> loans) {
        return new ActiveLoansResponse(List.copyOf(loans));
    }
}

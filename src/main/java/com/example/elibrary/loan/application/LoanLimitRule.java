package com.example.elibrary.loan.application;

import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;

/**
 * Rejects a borrow once the member already holds the configured number of active loans.
 *
 * <p>The limit is a constructor argument rather than a {@code LibraryProperties} lookup so the rule
 * carries no framework dependency and can be tested on its own.
 */
public final class LoanLimitRule implements BorrowRule {

    private final int maxActive;

    public LoanLimitRule(int maxActive) {
        this.maxActive = maxActive;
    }

    @Override
    public void check(BorrowContext context) {
        if (context.activeLoanCount() >= maxActive) {
            throw new LibraryException(ErrorCode.LOAN_LIMIT_REACHED);
        }
    }
}

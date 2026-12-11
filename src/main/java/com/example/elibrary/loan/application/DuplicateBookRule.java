package com.example.elibrary.loan.application;

import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;

/**
 * Rejects a borrow when the member already holds an active loan of the same book.
 *
 * <p>Scoped to one member on purpose: two different members may hold different copies of the same
 * book at the same time, and the copy count is what limits that.
 */
public final class DuplicateBookRule implements BorrowRule {

    @Override
    public void check(BorrowContext context) {
        if (context.alreadyBorrowedThisBook()) {
            throw new LibraryException(ErrorCode.DUPLICATE_ACTIVE_LOAN);
        }
    }
}

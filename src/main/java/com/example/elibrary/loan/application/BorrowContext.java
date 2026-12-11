package com.example.elibrary.loan.application;

import java.util.UUID;

/**
 * Everything a {@link BorrowRule} is allowed to look at, gathered once by
 * {@link LoanService} inside the borrow lock.
 *
 * <p>Passing the facts in rather than the repositories keeps rules free of I/O and lets each one be
 * exercised with a plain constructor call — no Spring context, no database, no service.
 *
 * @param bookId                  the book being borrowed
 * @param memberId                the member borrowing it, already trimmed
 * @param activeLoanCount         how many loans this member currently holds
 * @param alreadyBorrowedThisBook whether this member already has an active loan of this book
 */
public record BorrowContext(UUID bookId,
                            String memberId,
                            long activeLoanCount,
                            boolean alreadyBorrowedThisBook) {
}

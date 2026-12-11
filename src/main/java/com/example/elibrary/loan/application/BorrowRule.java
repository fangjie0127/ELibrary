package com.example.elibrary.loan.application;

/**
 * One precondition a member must satisfy before a loan is opened.
 *
 * <p>Rules are read-only: they inspect the {@link BorrowContext} handed to them and either return
 * or throw. All state changes happen after every rule has passed, so a rejected borrow cannot leave
 * a copy on loan or a half-written loan behind.
 *
 * <p>They also run inside the borrow lock, which is why they must not perform blocking work — no
 * I/O, no logging sinks, no calls into the repositories. Everything a rule needs is already on the
 * context.
 */
public interface BorrowRule {

    /**
     * @throws com.example.elibrary.common.error.LibraryException when the member may not borrow
     */
    void check(BorrowContext context);
}

package com.example.elibrary.loan.domain;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.book.domain.BookCopy;
import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Aggregate root recording that a member borrowed one copy for a while.
 *
 * <p>The loan is a historical fact; the copy's status is its consequence. Status and
 * {@code returnedAt} change together through {@link #returnCopy(Instant)}, so a loan cannot end up
 * returned without a timestamp or the other way round.
 */
public final class Loan {

    private final UUID id;
    private final UUID bookId;
    private final UUID copyId;
    private final int copyNo;
    private final String memberId;
    private final Instant borrowedAt;
    private final Instant dueAt;

    private Instant returnedAt;
    private LoanStatus status;

    private Loan(UUID id,
                 UUID bookId,
                 UUID copyId,
                 int copyNo,
                 String memberId,
                 Instant borrowedAt,
                 Instant dueAt) {
        this.id = id;
        this.bookId = bookId;
        this.copyId = copyId;
        this.copyNo = copyNo;
        this.memberId = memberId;
        this.borrowedAt = borrowedAt;
        this.dueAt = dueAt;
        this.status = LoanStatus.ACTIVE;
    }

    /**
     * Opens a loan for a copy that has already been taken out of its book. The due date is derived
     * here, from the injected clock, so tests can pin time.
     */
    public static Loan create(Book book, BookCopy copy, String memberId, Clock clock, Duration loanPeriod) {
        Instant borrowedAt = clock.instant();
        return new Loan(UUID.randomUUID(), book.id(), copy.id(), copy.copyNo(), memberId,
                borrowedAt, borrowedAt.plus(loanPeriod));
    }

    /**
     * Marks the loan returned and stamps the return time.
     *
     * @throws LibraryException with {@link ErrorCode#LOAN_ALREADY_RETURNED} when it is already closed
     */
    public void returnCopy(Instant now) {
        if (status == LoanStatus.RETURNED) {
            throw new LibraryException(ErrorCode.LOAN_ALREADY_RETURNED);
        }
        this.status = LoanStatus.RETURNED;
        this.returnedAt = Objects.requireNonNull(now, "now");
    }

    /**
     * Detached copy carrying the same state. Repositories store and return these, so a loan that is
     * mutated without being saved leaves no trace — the same rule a SQL row follows.
     */
    public Loan copy() {
        Loan copy = new Loan(id, bookId, copyId, copyNo, memberId, borrowedAt, dueAt);
        copy.status = status;
        copy.returnedAt = returnedAt;
        return copy;
    }

    public UUID id() {
        return id;
    }

    public UUID bookId() {
        return bookId;
    }

    public UUID copyId() {
        return copyId;
    }

    public int copyNo() {
        return copyNo;
    }

    public String memberId() {
        return memberId;
    }

    public Instant borrowedAt() {
        return borrowedAt;
    }

    public Instant dueAt() {
        return dueAt;
    }

    /**
     * @return when the copy came back, or {@code null} while the loan is active
     */
    public Instant returnedAt() {
        return returnedAt;
    }

    public LoanStatus status() {
        return status;
    }
}

package com.example.elibrary.book.domain;

import java.util.UUID;

/**
 * One physical copy of a {@link Book}. It is an entity: the library distinguishes two copies of the
 * same title even though readers consider them interchangeable.
 *
 * <p>Status transitions are package-private on purpose — a copy can only be lent or returned
 * through its aggregate root, which keeps "a copy cannot be lent twice" an invariant of the
 * aggregate rather than a rule every caller has to remember.
 */
public final class BookCopy {

    private final UUID id;
    private final int copyNo;
    private CopyStatus status;

    BookCopy(int copyNo) {
        this.id = UUID.randomUUID();
        this.copyNo = copyNo;
        this.status = CopyStatus.AVAILABLE;
    }

    public UUID id() {
        return id;
    }

    /**
     * Position of this copy within its book, starting at 1. Copies are picked in this order, so the
     * selection is deterministic.
     */
    public int copyNo() {
        return copyNo;
    }

    public CopyStatus status() {
        return status;
    }

    public boolean isAvailable() {
        return status == CopyStatus.AVAILABLE;
    }

    void markOnLoan() {
        this.status = CopyStatus.ON_LOAN;
    }

    void markAvailable() {
        this.status = CopyStatus.AVAILABLE;
    }
}

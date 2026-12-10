package com.example.elibrary.book.domain;

/**
 * State of a single {@link BookCopy}. Only the owning {@code Book} may move a copy between states.
 */
public enum CopyStatus {
    AVAILABLE,
    ON_LOAN
}

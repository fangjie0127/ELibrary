package com.example.elibrary.common.error;

/**
 * Stable, machine-readable failure codes.
 *
 * <p>Deliberately free of any HTTP type: the mapping from a code to a status code lives only in the
 * web layer, so the domain cannot express an HTTP concern even by accident.
 */
public enum ErrorCode {

    BOOK_NOT_FOUND("Book not found"),
    LOAN_NOT_FOUND("Loan not found"),
    BOOK_NOT_AVAILABLE("All copies of this book are currently on loan"),
    LOAN_LIMIT_REACHED("Member has reached the active loan limit"),
    DUPLICATE_ACTIVE_LOAN("Member already has an active loan for this book"),
    LOAN_ALREADY_RETURNED("Loan has already been returned"),
    LOAN_NOT_OWNED("Loan belongs to another member"),
    INVALID_MEMBER_ID("Member id is missing or invalid"),
    VALIDATION_FAILED("Request validation failed");

    private final String defaultMessage;

    ErrorCode(String defaultMessage) {
        this.defaultMessage = defaultMessage;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}

package com.example.elibrary.loan.domain;

/**
 * Lifecycle of a {@link Loan}. There is no overdue state: {@code dueAt} is recorded and shown, but
 * never used by a rule.
 */
public enum LoanStatus {
    ACTIVE,
    RETURNED
}

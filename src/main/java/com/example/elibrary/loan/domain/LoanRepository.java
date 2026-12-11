package com.example.elibrary.loan.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read and write access to loans.
 *
 * <p>Only the lookups the library actually performs are declared. A returned loan is a historical
 * fact, not a deleted record: it stays reachable through {@link #findById(UUID)} and simply stops
 * appearing in the active-only queries.
 */
public interface LoanRepository {

    /**
     * @return the loan stored under this id, or empty when there is none
     */
    Optional<Loan> findById(UUID id);

    /**
     * Loans of the member that are still {@link LoanStatus#ACTIVE}, most recently borrowed first.
     *
     * <p>The order is total: loans opened at the same instant are tie-broken by id, so callers see a
     * deterministic sequence instead of whatever the hash map happened to iterate.
     */
    List<Loan> findActiveByMemberId(String memberId);

    /**
     * Number of active loans the member holds. Agrees with the size of
     * {@link #findActiveByMemberId(String)} for the same member.
     */
    long countActiveByMemberId(String memberId);

    /**
     * Whether the member currently holds an active loan of this book — the read entry point for the
     * "one active loan per book per member" rule.
     */
    boolean existsActiveByMemberIdAndBookId(String memberId, UUID bookId);

    /**
     * Stores the loan, replacing any earlier entry stored under the same id.
     *
     * <p>As with {@link com.example.elibrary.book.domain.BookRepository#save}, an unsaved mutation
     * does not persist and implementations return detached instances, so the in-memory store keeps
     * the same rules as the SQL store that will replace it.
     */
    void save(Loan loan);
}

package com.example.elibrary.loan.infrastructure;

import com.example.elibrary.loan.domain.Loan;
import com.example.elibrary.loan.domain.LoanRepository;
import com.example.elibrary.loan.domain.LoanStatus;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Process-memory loan storage. Data is lost on restart, which is the intended scope of this service.
 *
 * <p>Stores and returns {@link Loan#copy() detached copies}. Sharing the caller's instance would
 * make an unsaved mutation look persisted, which is exactly the behaviour a database will not
 * provide — a change has to be followed by {@link #save(Loan)} to exist. Consistency of concurrent
 * reads and writes of the same loan is therefore the application services' job, enforced by the
 * single lock they hold around borrow and return (see {@code docs/adr/0002}).
 *
 * <p>{@link Component} rather than {@code @Repository}, for the same reason as the catalogue
 * repository: there is no persistence layer to translate exceptions from.
 */
@Component
public final class InMemoryLoanRepository implements LoanRepository {

    private static final Comparator<Loan> MOST_RECENT_FIRST = Comparator
            .comparing(Loan::borrowedAt)
            .reversed()
            .thenComparing(Loan::id);

    private final ConcurrentHashMap<UUID, Loan> loans = new ConcurrentHashMap<>();

    @Override
    public Optional<Loan> findById(UUID id) {
        return Optional.ofNullable(loans.get(id)).map(Loan::copy);
    }

    @Override
    public List<Loan> findActiveByMemberId(String memberId) {
        List<Loan> active = loans.values().stream()
                .filter(loan -> belongsTo(loan, memberId) && isActive(loan))
                .sorted(MOST_RECENT_FIRST)
                .toList();
        return active.stream().map(Loan::copy).toList();
    }

    @Override
    public long countActiveByMemberId(String memberId) {
        return loans.values().stream()
                .filter(loan -> belongsTo(loan, memberId) && isActive(loan))
                .count();
    }

    @Override
    public boolean existsActiveByMemberIdAndBookId(String memberId, UUID bookId) {
        return loans.values().stream()
                .anyMatch(loan -> belongsTo(loan, memberId) && isActive(loan) && loan.bookId().equals(bookId));
    }

    @Override
    public void save(Loan loan) {
        loans.put(Objects.requireNonNull(loan, "loan").id(), loan.copy());
    }

    private static boolean isActive(Loan loan) {
        return loan.status() == LoanStatus.ACTIVE;
    }

    private static boolean belongsTo(Loan loan, String memberId) {
        return Objects.equals(loan.memberId(), memberId);
    }
}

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
 * <p>Loans are stored by reference, never copied. {@link Loan} is mutable, and returning a copy
 * would hide every later change from readers: after a return, the copy still in the map would keep
 * reporting itself as active, so {@code existsActiveByMemberIdAndBookId} would lie until someone
 * saved the object a second time. Sharing the reference makes a state change visible immediately.
 * The price is that consistency of concurrent reads and writes of the same loan is not this class's
 * job — that belongs to the single lock the application services hold around borrow and return (see
 * {@code docs/adr/0002}). Adding a lock here would mean two locks and the wrong granularity.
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
        return Optional.ofNullable(loans.get(id));
    }

    @Override
    public List<Loan> findActiveByMemberId(String memberId) {
        List<Loan> active = loans.values().stream()
                .filter(loan -> belongsTo(loan, memberId) && isActive(loan))
                .sorted(MOST_RECENT_FIRST)
                .toList();
        return List.copyOf(active);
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
        loans.put(Objects.requireNonNull(loan, "loan").id(), loan);
    }

    private static boolean isActive(Loan loan) {
        return loan.status() == LoanStatus.ACTIVE;
    }

    private static boolean belongsTo(Loan loan, String memberId) {
        return Objects.equals(loan.memberId(), memberId);
    }
}

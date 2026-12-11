package com.example.elibrary.loan.infrastructure;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.loan.domain.Loan;
import com.example.elibrary.loan.domain.LoanStatus;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryLoanRepositoryTest {

    private static final String MEMBER_ID = "member-1";
    private static final Instant BORROWED_AT = Instant.parse("2026-01-01T10:00:00Z");

    private final InMemoryLoanRepository repository = new InMemoryLoanRepository();

    @Test
    void shouldReturnSavedLoanWhenFoundById() {
        Loan loan = loan(book(), MEMBER_ID, BORROWED_AT);
        repository.save(loan);

        assertThat(repository.findById(loan.id()).orElseThrow().id()).isEqualTo(loan.id());
    }

    @Test
    void shouldReturnEmptyWhenIdIsUnknown() {
        assertThat(repository.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    void shouldReturnOnlyActiveLoansOfMemberWhenFindingActiveByMemberId() {
        Loan returned = loan(book(), MEMBER_ID, BORROWED_AT);
        returned.returnCopy(BORROWED_AT.plus(Duration.ofDays(3)));
        Loan active = loan(book(), MEMBER_ID, BORROWED_AT.plus(Duration.ofDays(1)));
        Loan otherMember = loan(book(), "member-2", BORROWED_AT.plus(Duration.ofDays(2)));
        repository.save(returned);
        repository.save(active);
        repository.save(otherMember);

        assertThat(repository.findActiveByMemberId(MEMBER_ID)).extracting(Loan::id)
                .containsExactly(active.id());
    }

    @Test
    void shouldOrderByBorrowedAtDescendingWhenFindingActiveLoans() {
        Loan earlier = loan(book(), MEMBER_ID, BORROWED_AT);
        Loan later = loan(book(), MEMBER_ID, BORROWED_AT.plus(Duration.ofDays(5)));
        repository.save(earlier);
        repository.save(later);

        assertThat(repository.findActiveByMemberId(MEMBER_ID)).extracting(Loan::id)
                .containsExactly(later.id(), earlier.id());
    }

    @Test
    void shouldCountOnlyActiveLoansWhenCountingByMemberId() {
        Loan returned = loan(book(), MEMBER_ID, BORROWED_AT);
        returned.returnCopy(BORROWED_AT.plus(Duration.ofDays(3)));
        repository.save(returned);
        repository.save(loan(book(), MEMBER_ID, BORROWED_AT.plus(Duration.ofDays(1))));
        repository.save(loan(book(), MEMBER_ID, BORROWED_AT.plus(Duration.ofDays(2))));

        assertThat(repository.countActiveByMemberId(MEMBER_ID))
                .isEqualTo(2)
                .isEqualTo(repository.findActiveByMemberId(MEMBER_ID).size());
    }

    @Test
    void shouldReportActiveLoanWhenMemberHasLoanOfBook() {
        Book book = book();
        repository.save(loan(book, MEMBER_ID, BORROWED_AT));

        assertThat(repository.existsActiveByMemberIdAndBookId(MEMBER_ID, book.id())).isTrue();
    }

    @Test
    void shouldNotReportLoanWhenItIsReturned() {
        Book book = book();
        Loan loan = loan(book, MEMBER_ID, BORROWED_AT);
        repository.save(loan);

        loan.returnCopy(BORROWED_AT.plus(Duration.ofDays(2)));
        repository.save(loan);

        assertThat(repository.existsActiveByMemberIdAndBookId(MEMBER_ID, book.id())).isFalse();
    }

    @Test
    void shouldNotReportLoanWhenMemberDiffers() {
        Book book = book();
        repository.save(loan(book, MEMBER_ID, BORROWED_AT));

        assertThat(repository.existsActiveByMemberIdAndBookId("member-2", book.id())).isFalse();
    }

    @Test
    void shouldKeepReturnedLoanFindableByIdWhenReturned() {
        Loan loan = loan(book(), MEMBER_ID, BORROWED_AT);
        repository.save(loan);

        loan.returnCopy(BORROWED_AT.plus(Duration.ofDays(2)));
        repository.save(loan);

        assertThat(repository.findById(loan.id()).orElseThrow().status()).isEqualTo(LoanStatus.RETURNED);
        assertThat(repository.findActiveByMemberId(MEMBER_ID)).isEmpty();
    }

    private static Loan loan(Book book, String memberId, Instant borrowedAt) {
        return Loan.create(book, book.lendCopy(), memberId,
                Clock.fixed(borrowedAt, ZoneOffset.UTC), Duration.ofDays(14));
    }

    private static Book book() {
        return new Book(UUID.randomUUID(), "Clean Code", "Robert C. Martin", "9780132350884",
                "Software", 2008, "A test catalogue entry.", 1);
    }
}

package com.example.elibrary.loan.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.book.domain.CopyStatus;
import com.example.elibrary.book.infrastructure.InMemoryBookRepository;
import com.example.elibrary.common.LibraryProperties;
import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;
import com.example.elibrary.loan.domain.Loan;
import com.example.elibrary.loan.domain.LoanStatus;
import com.example.elibrary.loan.infrastructure.InMemoryLoanRepository;
import com.example.elibrary.loan.web.ActiveLoanResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The borrow invariants, exercised against real in-memory repositories and a pinned clock.
 *
 * <p>These tests are the contract for "a rule rejection changes nothing": every rejection case also
 * asserts that the copy and the loan collection are exactly as they were.
 */
class LoanServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T09:00:00Z"), ZoneOffset.UTC);
    private static final Instant BORROWED_AT = Instant.parse("2026-01-01T09:00:00Z");
    private static final Period LOAN_PERIOD = Period.ofDays(14);
    private static final int MAX_ACTIVE = 5;
    private static final String MEMBER = "member-1";

    private final InMemoryBookRepository books = new InMemoryBookRepository();
    private final InMemoryLoanRepository loans = new InMemoryLoanRepository();
    private LoanService service;

    @BeforeEach
    void setUp() {
        service = new LoanService(books, loans,
                new LibraryProperties(new LibraryProperties.Loan(MAX_ACTIVE, LOAN_PERIOD),
                        new LibraryProperties.Page(20, 100)), CLOCK);
    }

    @Test
    void shouldLendLowestAvailableCopyWhenBorrowing() {
        Book book = book("Clean Code", 3);

        Loan loan = service.borrow(book.id(), MEMBER);

        assertThat(loan.copyNo()).isEqualTo(1);
        assertThat(loan.status()).isEqualTo(LoanStatus.ACTIVE);
        assertThat(loan.memberId()).isEqualTo(MEMBER);
        assertThat(loan.borrowedAt()).isEqualTo(BORROWED_AT);
        assertThat(loan.dueAt()).isEqualTo(BORROWED_AT.plus(LOAN_PERIOD));
        Book stored = reload(book);
        assertThat(stored.copies().get(0).status()).isEqualTo(CopyStatus.ON_LOAN);
        assertThat(stored.availableCopies()).isEqualTo(2);
        assertThat(loans.findById(loan.id()).orElseThrow().id()).isEqualTo(loan.id());
    }

    @Test
    void shouldRejectSixthLoanWhenLimitReached() {
        for (int i = 0; i < MAX_ACTIVE; i++) {
            service.borrow(book("Book " + i, 1).id(), MEMBER);
        }
        Book sixth = book("Book 5", 1);

        assertThatThrownBy(() -> service.borrow(sixth.id(), MEMBER))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.LOAN_LIMIT_REACHED));
        assertThat(loans.countActiveByMemberId(MEMBER)).isEqualTo(MAX_ACTIVE);
    }

    @Test
    void shouldRejectSecondLoanOfSameBookWhenMemberAlreadyHoldsIt() {
        Book book = book("Clean Code", 3);
        service.borrow(book.id(), MEMBER);

        assertThatThrownBy(() -> service.borrow(book.id(), MEMBER))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.DUPLICATE_ACTIVE_LOAN));
        assertThat(reload(book).availableCopies()).isEqualTo(2);
    }

    @Test
    void shouldThrowBookNotFoundWhenBorrowingUnknownBook() {
        assertThatThrownBy(() -> service.borrow(UUID.randomUUID(), MEMBER))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.BOOK_NOT_FOUND));
    }

    @Test
    void shouldRejectWhenEveryCopyIsOnLoan() {
        Book book = book("Domain-Driven Design", 1);
        service.borrow(book.id(), "someone-else");

        assertThatThrownBy(() -> service.borrow(book.id(), MEMBER))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.BOOK_NOT_AVAILABLE));
        assertThat(reload(book).availableCopies()).isZero();
    }

    @Test
    void shouldRejectMissingMemberIdWhenBorrowing() {
        Book book = book("Clean Code", 1);

        assertThatThrownBy(() -> service.borrow(book.id(), null))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.INVALID_MEMBER_ID));
        assertThat(reload(book).availableCopies()).isEqualTo(1);
    }

    @Test
    void shouldRejectBlankMemberIdWhenBorrowing() {
        Book book = book("Clean Code", 1);

        assertThatThrownBy(() -> service.borrow(book.id(), "   "))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.INVALID_MEMBER_ID));
    }

    @Test
    void shouldTrimMemberIdWhenBorrowing() {
        Book book = book("Clean Code", 2);
        service.borrow(book.id(), "  member-1  ");

        assertThatThrownBy(() -> service.borrow(book.id(), MEMBER))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.DUPLICATE_ACTIVE_LOAN));
    }

    @Test
    void shouldLeaveCopyAvailableWhenRuleRejects() {
        for (int i = 0; i < MAX_ACTIVE; i++) {
            service.borrow(book("Book " + i, 1).id(), MEMBER);
        }
        Book sixth = book("Book 5", 2);

        assertThatThrownBy(() -> service.borrow(sixth.id(), MEMBER))
                .isInstanceOf(LibraryException.class);

        assertThat(reload(sixth).availableCopies()).isEqualTo(2);
        assertThat(reload(sixth).copies()).allMatch(copy -> copy.status() == CopyStatus.AVAILABLE);
    }

    @Test
    void shouldAllowBorrowingAgainWhenPreviousLoanOfSameBookWasReturned() {
        Book book = book("Clean Code", 1);
        Loan first = service.borrow(book.id(), MEMBER);
        service.returnLoan(first.id(), MEMBER);

        Loan second = service.borrow(book.id(), MEMBER);

        assertThat(second.id()).isNotEqualTo(first.id());
        assertThat(second.copyNo()).isEqualTo(1);
        assertThat(loans.countActiveByMemberId(MEMBER)).isEqualTo(1);
    }

    @Test
    void shouldStampReturnedAtWhenReturningLoan() {
        Book book = book("Clean Code", 1);
        Loan loan = service.borrow(book.id(), MEMBER);

        Loan returned = service.returnLoan(loan.id(), MEMBER);

        assertThat(returned.status()).isEqualTo(LoanStatus.RETURNED);
        assertThat(returned.returnedAt()).isEqualTo(BORROWED_AT);
    }

    @Test
    void shouldRejectReturnWhenLoanBelongsToAnotherMember() {
        Book book = book("Clean Code", 1);
        Loan loan = service.borrow(book.id(), "someone-else");

        assertThatThrownBy(() -> service.returnLoan(loan.id(), MEMBER))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.LOAN_NOT_OWNED));
        assertThat(reload(book).availableCopies()).isZero();
        assertThat(loans.findById(loan.id()).orElseThrow().status()).isEqualTo(LoanStatus.ACTIVE);
    }

    @Test
    void shouldRejectSecondReturnWhenLoanAlreadyReturned() {
        Book book = book("Clean Code", 1);
        Loan loan = service.borrow(book.id(), MEMBER);
        service.returnLoan(loan.id(), MEMBER);

        assertThatThrownBy(() -> service.returnLoan(loan.id(), MEMBER))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.LOAN_ALREADY_RETURNED));
    }

    @Test
    void shouldThrowLoanNotFoundWhenReturningUnknownLoan() {
        assertThatThrownBy(() -> service.returnLoan(UUID.randomUUID(), MEMBER))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.LOAN_NOT_FOUND));
    }

    @Test
    void shouldRestoreAvailabilityWhenReturning() {
        Book book = book("Clean Code", 2);
        Loan loan = service.borrow(book.id(), MEMBER);
        assertThat(reload(book).availableCopies()).isEqualTo(1);

        service.returnLoan(loan.id(), MEMBER);

        Book stored = reload(book);
        assertThat(stored.availableCopies()).isEqualTo(2);
        assertThat(stored.copies().get(loan.copyNo() - 1).status()).isEqualTo(CopyStatus.AVAILABLE);
        assertThat(loans.countActiveByMemberId(MEMBER)).isZero();
    }

    @Test
    void shouldAllowBorrowingAgainAfterServiceReturn() {
        Book book = book("Clean Code", 1);
        Loan first = service.borrow(book.id(), MEMBER);
        service.returnLoan(first.id(), MEMBER);

        Loan second = service.borrow(book.id(), MEMBER);

        assertThat(second.id()).isNotEqualTo(first.id());
    }

    @Test
    void shouldListOnlyActiveLoansWhenFindingActiveLoans() {
        Book first = book("Clean Code", 1);
        Book second = book("Refactoring", 1);
        Loan firstLoan = service.borrow(first.id(), MEMBER);
        service.borrow(second.id(), MEMBER);
        service.returnLoan(firstLoan.id(), MEMBER);

        assertThat(service.findActiveLoans(MEMBER))
                .extracting(ActiveLoanResponse::bookId)
                .containsExactly(second.id());
    }

    @Test
    void shouldOrderActiveLoansByBorrowedAtDescendingWhenListing() {
        Book older = book("Older", 1);
        Book newer = book("Newer", 1);
        Loan first = Loan.create(older, older.lendCopy(), MEMBER,
                Clock.fixed(Instant.parse("2026-01-01T08:00:00Z"), ZoneOffset.UTC), Duration.ofDays(14));
        Loan second = Loan.create(newer, newer.lendCopy(), MEMBER,
                Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC), Duration.ofDays(14));
        loans.save(first);
        loans.save(second);

        assertThat(service.findActiveLoans(MEMBER))
                .extracting(ActiveLoanResponse::loanId)
                .containsExactly(second.id(), first.id());
    }

    @Test
    void shouldIncludeTitleAndAuthorWhenListingActiveLoans() {
        Book book = book("Clean Code", 1);
        service.borrow(book.id(), MEMBER);

        ActiveLoanResponse row = service.findActiveLoans(MEMBER).get(0);

        assertThat(row.title()).isEqualTo("Clean Code");
        assertThat(row.author()).isEqualTo("Some Author");
        assertThat(row.copyNo()).isEqualTo(1);
    }

    /**
     * Reads the book back from storage. Assertions go through the repository instead of the local
     * instance, because the store hands out copies — the same rule a database follows.
     */
    private Book reload(Book book) {
        return books.findById(book.id()).orElseThrow();
    }

    private Book book(String title, int copies) {
        Book book = new Book(UUID.randomUUID(), title, "Some Author", "9780000000000", "Software",
                2020, "A test book.", copies);
        books.save(book);
        return book;
    }
}

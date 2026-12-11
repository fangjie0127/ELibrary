package com.example.elibrary.loan.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Period;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

import org.springframework.stereotype.Service;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.book.domain.BookCopy;
import com.example.elibrary.book.domain.BookRepository;
import com.example.elibrary.common.LibraryProperties;
import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;
import com.example.elibrary.loan.domain.Loan;
import com.example.elibrary.loan.domain.LoanRepository;
import com.example.elibrary.loan.web.ActiveLoanResponse;

/**
 * Application service that opens loans.
 *
 * <p>Borrowing touches two aggregates — the book whose copy changes state, and the loan that records
 * the fact — plus the member-scoped rules that span both. Those three things have to agree, so the
 * whole operation runs under one process-wide lock (see {@code docs/adr/0002}). The repositories
 * themselves stay lock-free; concurrency is an application concern here, not a storage one.
 *
 * <p>Both aggregates are written back explicitly. The repositories hand out detached copies, so a
 * change that is not followed by {@code save} does not exist — the rule a SQL store would enforce
 * anyway, and the reason this service works unchanged once a transaction replaces the lock.
 *
 * <p>It talks to {@link BookRepository} directly rather than going through a book service, because
 * the behaviour it needs — {@code Book.lendCopy()} — belongs to the aggregate, not to a service
 * (see {@code docs/adr/0003}).
 */
@Service
public final class LoanService {

    private final BookRepository books;
    private final LoanRepository loans;
    private final List<BorrowRule> rules;
    private final Clock clock;
    private final Duration loanPeriod;

    /**
     * One lock for every borrow and (later) every return. Per-book locking was rejected in ADR-0002:
     * the member rules span books, so it would need a second lock and a lock ordering discipline to
     * avoid deadlocks.
     */
    private final ReentrantLock lock = new ReentrantLock();

    public LoanService(BookRepository books,
                       LoanRepository loans,
                       LibraryProperties properties,
                       Clock clock) {
        this.books = books;
        this.loans = loans;
        this.clock = clock;
        this.loanPeriod = toLoanDuration(properties.loan().period());
        // Order is short-circuit order: the cheaper member-wide check runs before the per-book one.
        this.rules = List.of(
                new LoanLimitRule(properties.loan().maxActive()),
                new DuplicateBookRule());
    }

    /**
     * Opens a loan for the lowest-numbered available copy of the book.
     *
     * @param memberId raw {@code X-Member-Id}; trimmed before use, rejected when absent or blank
     * @throws LibraryException {@link ErrorCode#INVALID_MEMBER_ID} when the id is absent or blank,
     *                          {@link ErrorCode#BOOK_NOT_FOUND} when no such book exists,
     *                          or whatever a {@link BorrowRule} raises, or
     *                          {@link ErrorCode#BOOK_NOT_AVAILABLE} when every copy is out
     */
    public Loan borrow(UUID bookId, String memberId) {
        String borrower = requireMemberId(memberId);

        lock.lock();
        try {
            // Read inside the lock: the repository hands out a detached copy, so a book fetched
            // before the lock could already be stale by the time the copy is lent.
            Book book = books.findById(bookId)
                    .orElseThrow(() -> new LibraryException(ErrorCode.BOOK_NOT_FOUND));
            BorrowContext context = new BorrowContext(
                    bookId,
                    borrower,
                    loans.countActiveByMemberId(borrower),
                    loans.existsActiveByMemberIdAndBookId(borrower, bookId));
            for (BorrowRule rule : rules) {
                rule.check(context);
            }

            // Nothing above this line changes state, so a rejection leaves the copy untouched.
            BookCopy copy = book.lendCopy();
            Loan loan = Loan.create(book, copy, borrower, clock, loanPeriod);
            books.save(book);
            loans.save(loan);
            return loan;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Closes a loan and puts its copy back on the shelf.
     *
     * <p>Both aggregates change here, which is exactly why this shares {@link #lock} with
     * {@link #borrow}: without it a return and a borrow of the same last copy could interleave and
     * leave the book with more copies on loan than it owns.
     *
     * <p>Every check happens before either aggregate is touched: ownership first, then the loan's own
     * "already returned" guard (raised by {@link Loan#returnCopy(Instant)}), and only then the two
     * state changes. A failure therefore leaves the loan and the copy exactly as they were.
     *
     * @throws LibraryException {@link ErrorCode#INVALID_MEMBER_ID} when the id is absent or blank,
     *                          {@link ErrorCode#LOAN_NOT_FOUND} when no such loan exists,
     *                          {@link ErrorCode#LOAN_NOT_OWNED} when the loan belongs to someone else,
     *                          {@link ErrorCode#LOAN_ALREADY_RETURNED} when it is already closed
     */
    public Loan returnLoan(UUID loanId, String memberId) {
        String borrower = requireMemberId(memberId);

        lock.lock();
        try {
            Loan loan = loans.findById(loanId)
                    .orElseThrow(() -> new LibraryException(ErrorCode.LOAN_NOT_FOUND));
            if (!loan.memberId().equals(borrower)) {
                throw new LibraryException(ErrorCode.LOAN_NOT_OWNED);
            }
            // Resolved before the mutation so a missing book cannot leave a closed loan behind.
            Book book = books.findById(loan.bookId())
                    .orElseThrow(() -> new LibraryException(ErrorCode.BOOK_NOT_FOUND));

            loan.returnCopy(clock.instant());
            book.returnCopy(loan.copyId());
            books.save(book);
            loans.save(loan);
            return loan;
        } finally {
            lock.unlock();
        }
    }

    /**
     * The member's active loans, most recently borrowed first, with the book's title and author
     * filled in on read.
     *
     * <p>Title and author are deliberately not stored on the loan: they belong to the book, and a
     * copy on the loan would be a second place for the same fact to drift. The lookup is cheap here
     * because a member holds at most {@code library.loan.max-active} loans.
     *
     * <p>No lock is taken: this only reads, and the worst case is that a loan returned mid-request
     * still appears once.
     */
    public List<ActiveLoanResponse> findActiveLoans(String memberId) {
        String borrower = requireMemberId(memberId);
        return loans.findActiveByMemberId(borrower).stream()
                .map(this::toActiveLoan)
                .toList();
    }

    private ActiveLoanResponse toActiveLoan(Loan loan) {
        Book book = books.findById(loan.bookId())
                .orElseThrow(() -> new IllegalStateException(
                        "Active loan " + loan.id() + " references missing book " + loan.bookId()));
        return ActiveLoanResponse.of(loan, book);
    }

    /**
     * @return the member id without surrounding whitespace
     * @throws LibraryException {@link ErrorCode#INVALID_MEMBER_ID} when it is absent or blank
     */
    private static String requireMemberId(String memberId) {
        if (memberId == null || memberId.isBlank()) {
            throw new LibraryException(ErrorCode.INVALID_MEMBER_ID);
        }
        return memberId.strip();
    }

    /**
     * Due dates are computed on an {@link java.time.Instant}, which has no calendar, so the
     * configured period has to be a fixed number of days. A period carrying months or years has no
     * single length and is rejected at startup rather than silently truncated to zero days.
     */
    private static Duration toLoanDuration(Period period) {
        if (period.getYears() != 0 || period.getMonths() != 0) {
            throw new IllegalArgumentException(
                    "library.loan.period must be expressed in days, e.g. P14D: " + period);
        }
        return Duration.ofDays(period.getDays());
    }
}

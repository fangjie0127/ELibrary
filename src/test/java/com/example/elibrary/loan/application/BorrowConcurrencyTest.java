package com.example.elibrary.loan.application;

import java.time.Clock;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.book.infrastructure.InMemoryBookRepository;
import com.example.elibrary.common.LibraryProperties;
import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;
import com.example.elibrary.loan.infrastructure.InMemoryLoanRepository;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The only evidence that the process-wide lock in {@link LoanService} is doing anything.
 *
 * <p>Ten members start at the same instant and race for a book with one copy. The lock has to turn
 * that into exactly one success; without it, several threads would read "one copy available" and all
 * of them would lend it.
 */
class BorrowConcurrencyTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T09:00:00Z"), ZoneOffset.UTC);
    private static final int RACERS = 10;
    private static final int TIMEOUT_SECONDS = 10;

    private final InMemoryBookRepository books = new InMemoryBookRepository();
    private final InMemoryLoanRepository loans = new InMemoryLoanRepository();

    @Test
    void shouldLendExactlyOnceWhenTenMembersRaceForTheLastCopy() throws Exception {
        LoanService service = new LoanService(books, loans,
                new LibraryProperties(new LibraryProperties.Loan(5, Period.ofDays(14)),
                        new LibraryProperties.Page(20, 100)), CLOCK);
        Book book = new Book(UUID.randomUUID(), "Last Copy", "Some Author", "9780000000000",
                "Software", 2020, "A test book.", 1);
        books.save(book);

        CountDownLatch ready = new CountDownLatch(RACERS);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(RACERS);

        try {
            List<Callable<ErrorCode>> tasks = new ArrayList<>();
            for (int i = 0; i < RACERS; i++) {
                String memberId = "member-" + i;
                tasks.add(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        service.borrow(book.id(), memberId);
                        return null;
                    } catch (LibraryException ex) {
                        return ex.code();
                    }
                });
            }

            List<Future<ErrorCode>> futures = tasks.stream().map(pool::submit).toList();
            ready.await();
            start.countDown();

            List<ErrorCode> outcomes = new ArrayList<>();
            for (Future<ErrorCode> future : futures) {
                outcomes.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }

            assertThat(outcomes).filteredOn(code -> code == null).hasSize(1);
            assertThat(outcomes).filteredOn(code -> code != null)
                    .hasSize(RACERS - 1)
                    .containsOnly(ErrorCode.BOOK_NOT_AVAILABLE);
            assertThat(books.findById(book.id()).orElseThrow().availableCopies()).isZero();
            long activeLoans = IntStream.range(0, RACERS)
                    .mapToLong(i -> loans.countActiveByMemberId("member-" + i))
                    .sum();
            assertThat(activeLoans).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }
}

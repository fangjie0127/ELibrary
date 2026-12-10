package com.example.elibrary.book.domain;

import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookTest {

    private static final UUID BOOK_ID = UUID.randomUUID();

    @Test
    void shouldNumberCopiesFromOneWhenCreated() {
        Book book = bookWith(3);

        assertThat(book.copies()).extracting(BookCopy::copyNo).containsExactly(1, 2, 3);
        assertThat(book.copies()).allSatisfy(copy -> assertThat(copy.status()).isEqualTo(CopyStatus.AVAILABLE));
    }

    @Test
    void shouldReportDerivedCopyCounts() {
        Book book = bookWith(3);

        assertThat(book.totalCopies()).isEqualTo(3);
        assertThat(book.availableCopies()).isEqualTo(3);
    }

    @Test
    void shouldLendCopyWithLowestCopyNoWhenSeveralAreAvailable() {
        Book book = bookWith(3);

        BookCopy lent = book.lendCopy();

        assertThat(lent.copyNo()).isEqualTo(1);
        assertThat(lent.status()).isEqualTo(CopyStatus.ON_LOAN);
        assertThat(book.availableCopies()).isEqualTo(2);
        assertThat(book.totalCopies()).isEqualTo(3);
    }

    @Test
    void shouldLendNextCopyWhenLowestIsAlreadyOnLoan() {
        Book book = bookWith(3);
        book.lendCopy();

        BookCopy second = book.lendCopy();

        assertThat(second.copyNo()).isEqualTo(2);
        assertThat(book.availableCopies()).isEqualTo(1);
    }

    @Test
    void shouldRejectLendingWhenEveryCopyIsOnLoan() {
        Book book = bookWith(2);
        book.lendCopy();
        book.lendCopy();

        assertThatThrownBy(book::lendCopy)
                .isInstanceOfSatisfying(LibraryException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.BOOK_NOT_AVAILABLE));
    }

    @Test
    void shouldMakeCopyAvailableAgainWhenReturned() {
        Book book = bookWith(2);
        BookCopy lent = book.lendCopy();

        book.returnCopy(lent.id());

        assertThat(lent.status()).isEqualTo(CopyStatus.AVAILABLE);
        assertThat(book.availableCopies()).isEqualTo(2);
    }

    @Test
    void shouldLendReturnedCopyAgain() {
        Book book = bookWith(1);
        BookCopy first = book.lendCopy();
        book.returnCopy(first.id());

        BookCopy second = book.lendCopy();

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.copyNo()).isEqualTo(1);
    }

    @Test
    void shouldRejectReturningCopyOfAnotherBook() {
        Book book = bookWith(1);
        UUID foreignCopyId = bookWith(1).copies().getFirst().id();

        assertThatThrownBy(() -> book.returnCopy(foreignCopyId))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldExposeCopiesAsUnmodifiableList() {
        Book book = bookWith(2);
        List<BookCopy> copies = book.copies();

        assertThatThrownBy(() -> copies.add(book.copies().getFirst()))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldRejectBookWithoutCopies() {
        assertThatThrownBy(() -> bookWith(0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Book bookWith(int copyCount) {
        return new Book(BOOK_ID, "Clean Code", "Robert C. Martin", "9780132350884", "Software", 2008,
                "A handbook of agile software craftsmanship.", copyCount);
    }
}

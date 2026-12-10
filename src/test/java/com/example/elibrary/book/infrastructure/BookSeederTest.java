package com.example.elibrary.book.infrastructure;

import com.example.elibrary.book.domain.Book;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BookSeederTest {

    private final InMemoryBookRepository repository = new InMemoryBookRepository();

    @Test
    void shouldSeedNineBooksWhenRepositoryIsEmpty() {
        seed();

        assertThat(repository.countMatching(null)).isEqualTo(9);
    }

    @Test
    void shouldKeepCopyCountBetweenOneAndThreeWhenSeeded() {
        List<Book> books = seed();

        assertThat(books).allSatisfy(book -> {
            assertThat(book.totalCopies()).isBetween(1, 3);
            assertThat(book.availableCopies()).isEqualTo(book.totalCopies());
        });
    }

    @Test
    void shouldSeedAtLeastOneSingleCopyBookWhenSeeded() {
        List<Book> books = seed();

        assertThat(books).anySatisfy(book -> assertThat(book.totalCopies()).isEqualTo(1));
    }

    @Test
    void shouldSeedAtLeastOnePeriodicalWhenSeeded() {
        List<Book> books = seed();

        assertThat(books).extracting(Book::category).contains("Periodicals");
    }

    @Test
    void shouldNotSeedTwiceWhenSeedIsCalledTwice() {
        seed();
        seed();

        assertThat(repository.countMatching(null)).isEqualTo(9);
    }

    @Test
    void shouldFindSeededBooksByAuthorIgnoringCaseWhenSearching() {
        seed();

        assertThat(repository.search("martin fowler", 0, 10))
                .extracting(Book::title)
                .containsExactly("Refactoring");
    }

    @Test
    void shouldFindSeededBookByIsbnWhenSearching() {
        seed();

        assertThat(repository.search("9780321125217", 0, 10))
                .extracting(Book::title)
                .containsExactly("Domain-Driven Design");
    }

    private List<Book> seed() {
        new BookSeeder(repository).seed();
        return repository.search(null, 0, 100);
    }
}

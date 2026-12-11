package com.example.elibrary.book.infrastructure;

import com.example.elibrary.book.domain.Book;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InMemoryBookRepositoryTest {

    private final InMemoryBookRepository repository = new InMemoryBookRepository();

    @Test
    void shouldReturnSavedBookWhenFoundById() {
        Book book = book("Clean Code", "Robert C. Martin", "9780132350884");
        repository.save(book);

        assertThat(repository.findById(book.id()).orElseThrow().id()).isEqualTo(book.id());
    }

    @Test
    void shouldReturnEmptyWhenIdIsUnknown() {
        assertThat(repository.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    void shouldReplaceExistingEntryWhenSavedWithSameId() {
        Book original = book("Clean Code", "Robert C. Martin", "9780132350884");
        repository.save(original);
        Book replacement = book(original.id(), "Clean Architecture", "Robert C. Martin", "9780134494166");

        repository.save(replacement);

        List<Book> all = repository.search(null, 0, 10);
        assertThat(all).hasSize(1);
        assertThat(all.getFirst().title()).isEqualTo("Clean Architecture");
    }

    @Test
    void shouldMatchTitleIgnoringCaseWhenSearching() {
        Book book = book("Clean Code", "Robert C. Martin", "9780132350884");
        repository.save(book);

        assertThat(repository.search("clean code", 0, 10)).extracting(Book::id).containsExactly(book.id());
    }

    @Test
    void shouldMatchAuthorIgnoringCaseWhenSearching() {
        Book book = book("Clean Code", "Robert C. Martin", "9780132350884");
        repository.save(book);

        assertThat(repository.search("MARTIN", 0, 10)).extracting(Book::id).containsExactly(book.id());
    }

    @Test
    void shouldMatchIsbnWhenSearching() {
        Book book = book("Clean Code", "Robert C. Martin", "9780132350884");
        repository.save(book);

        assertThat(repository.search("0132350", 0, 10)).extracting(Book::id).containsExactly(book.id());
    }

    @Test
    void shouldReturnEverythingWhenKeywordIsNull() {
        Book first = book("Clean Code", "Robert C. Martin", "9780132350884");
        Book second = book("Refactoring", "Martin Fowler", "9780134757599");
        repository.save(first);
        repository.save(second);

        assertThat(repository.search(null, 0, 10)).extracting(Book::id)
                .containsExactlyInAnyOrder(first.id(), second.id());
    }

    @Test
    void shouldReturnEverythingWhenKeywordIsBlank() {
        Book book = book("Clean Code", "Robert C. Martin", "9780132350884");
        repository.save(book);

        assertThat(repository.search("   ", 0, 10)).extracting(Book::id).containsExactly(book.id());
    }

    @Test
    void shouldPageWithoutOverlapWhenSizeIsSmallerThanMatches() {
        Book alpha = book("Alpha", "Author A", "111");
        Book bravo = book("Bravo", "Author B", "222");
        Book charlie = book("Charlie", "Author C", "333");
        repository.save(alpha);
        repository.save(bravo);
        repository.save(charlie);

        List<Book> firstPage = repository.search(null, 0, 2);
        List<Book> secondPage = repository.search(null, 1, 2);
        List<Book> firstPageAgain = repository.search(null, 0, 2);

        assertThat(firstPage).extracting(Book::id).containsExactly(alpha.id(), bravo.id());
        assertThat(secondPage).extracting(Book::id).containsExactly(charlie.id());
        assertThat(firstPage).extracting(Book::id)
                .doesNotContainAnyElementsOf(secondPage.stream().map(Book::id).toList());
        assertThat(firstPageAgain).extracting(Book::id)
                .containsExactlyElementsOf(firstPage.stream().map(Book::id).toList());
    }

    @Test
    void shouldReturnEmptyListWhenPageIsBeyondLastPage() {
        repository.save(book("Alpha", "Author A", "111"));

        assertThat(repository.search(null, 5, 10)).isEmpty();
    }

    @Test
    void shouldCountAllBooksWhenKeywordIsNull() {
        repository.save(book("Alpha", "Author A", "111"));
        repository.save(book("Bravo", "Author B", "222"));

        assertThat(repository.countMatching(null)).isEqualTo(2);
    }

    @Test
    void shouldCountOnlyMatchingBooksWhenKeywordIsGiven() {
        repository.save(book("Alpha", "Author A", "111"));
        repository.save(book("Bravo", "Author B", "222"));

        assertThat(repository.countMatching("bravo")).isEqualTo(1);
    }

    @Test
    void shouldRejectNegativePageWhenSearching() {
        assertThatThrownBy(() -> repository.search(null, -1, 10))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectNonPositiveSizeWhenSearching() {
        assertThatThrownBy(() -> repository.search(null, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> repository.search(null, 0, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Book book(String title, String author, String isbn) {
        return book(UUID.randomUUID(), title, author, isbn);
    }

    private static Book book(UUID id, String title, String author, String isbn) {
        return new Book(id, title, author, isbn, "Software", 2008, "A test catalogue entry.", 1);
    }
}

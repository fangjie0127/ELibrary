package com.example.elibrary.book.infrastructure;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.book.domain.BookRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Writes a small catalogue on startup, so the API has something to browse before anything has been
 * created through HTTP.
 *
 * <p>It is an {@link ApplicationRunner} because the catalogue is written once the context is ready,
 * which keeps the write out of bean construction. It is disabled under the {@code test} profile
 * because tests assert on data they insert themselves — a seeded catalogue would make every
 * assertion depend on the seed's contents.
 *
 * <p>A periodical is not a separate concept here: it is one value of {@code category}, which is why
 * this class needs no branch for it.
 */
@Component
@Profile("!test")
public final class BookSeeder implements ApplicationRunner {

    private final BookRepository repository;

    public BookSeeder(BookRepository repository) {
        this.repository = repository;
    }

    @Override
    public void run(ApplicationArguments args) {
        seed();
    }

    /**
     * Package-private so tests can exercise the seed without starting Spring.
     */
    void seed() {
        if (repository.countMatching(null) > 0) {
            return;
        }
        List.of(
                book("Clean Code", "Robert C. Martin", "9780132350884", "Software", 2008, 3,
                        "A handbook of agile software craftsmanship."),
                book("The Pragmatic Programmer", "Andrew Hunt, David Thomas", "9780201616224",
                        "Software", 1999, 2, "Your journey to mastery, from journeyman to master."),
                book("Designing Data-Intensive Applications", "Martin Kleppmann", "9781449373320",
                        "Software", 2017, 3, "The big ideas behind reliable, scalable systems."),
                book("Domain-Driven Design", "Eric Evans", "9780321125217", "Software", 2003, 1,
                        "Tackling complexity in the heart of software."),
                book("Refactoring", "Martin Fowler", "9780134757599", "Software", 2018, 2,
                        "Improving the design of existing code."),
                book("Sapiens", "Yuval Noah Harari", "9780062316097", "History", 2011, 2,
                        "A brief history of humankind."),
                book("Thinking, Fast and Slow", "Daniel Kahneman", "9780374533557", "Psychology",
                        2011, 1, "Two systems that shape how we judge and decide."),
                book("Nature, Vol. 620", "Springer Nature", "9783031436300", "Periodicals", 2023, 3,
                        "A weekly issue of the general science journal."),
                book("The Economist, Vol. 449", "The Economist Group", "9783031436317", "Periodicals",
                        2023, 2, "A weekly issue of the news magazine.")
        ).forEach(repository::save);
    }

    private static Book book(String title, String author, String isbn, String category, int publishedYear,
                             int copyCount, String description) {
        return new Book(UUID.randomUUID(), title, author, isbn, category, publishedYear, description, copyCount);
    }
}

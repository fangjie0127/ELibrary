package com.example.elibrary.book.infrastructure;

import com.example.elibrary.book.domain.BookRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves that the {@code test} profile is activated by {@code src/test/resources/application.properties}
 * for every test, not by an annotation on this class — hence the deliberate absence of
 * {@code @ActiveProfiles}.
 */
@SpringBootTest
class BookSeederProfileTest {

    private final ApplicationContext context;

    @Autowired
    BookSeederProfileTest(ApplicationContext context) {
        this.context = context;
    }

    @Test
    void shouldNotRegisterSeederWhenRunningWithTestProfile() {
        assertThat(context.getBeanNamesForType(BookSeeder.class)).isEmpty();
    }

    @Test
    void shouldLeaveBookRepositoryEmptyWhenRunningWithTestProfile() {
        assertThat(context.getBean(BookRepository.class).countMatching(null)).isZero();
    }
}

package com.example.elibrary.book.web;

import java.time.Clock;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.example.elibrary.book.application.BookQueryService;
import com.example.elibrary.book.domain.Book;
import com.example.elibrary.book.infrastructure.InMemoryBookRepository;
import com.example.elibrary.common.LibraryProperties;
import com.example.elibrary.common.web.GlobalExceptionHandler;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies the HTTP contract of the two read endpoints through a real service and a real in-memory
 * repository, so the 400 and 404 paths exercise the same code the application runs. Only the
 * servlet container is replaced.
 */
class BookControllerTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T09:00:00Z"), ZoneOffset.UTC);

    private final InMemoryBookRepository repository = new InMemoryBookRepository();
    private MockMvc mockMvc;
    private Book cleanCode;

    @BeforeEach
    void setUp() {
        cleanCode = book("Clean Code", "Robert C. Martin", 3);
        repository.save(cleanCode);
        repository.save(book("Refactoring", "Martin Fowler", 2));
        repository.save(book("Sapiens", "Yuval Noah Harari", 1));

        mockMvc = MockMvcBuilders
                .standaloneSetup(new BookController(new BookQueryService(repository, properties())))
                .setControllerAdvice(new GlobalExceptionHandler(CLOCK))
                .build();
    }

    @Test
    void shouldReturnPageMetadataWhenListingBooks() throws Exception {
        mockMvc.perform(get("/api/v1/books"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content.length()").value(3));
    }

    @Test
    void shouldMatchTitleWhenFiltering() throws Exception {
        mockMvc.perform(get("/api/v1/books").param("q", "clean"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Clean Code"));
    }

    @Test
    void shouldMatchAuthorWhenFiltering() throws Exception {
        mockMvc.perform(get("/api/v1/books").param("q", "martin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void shouldRejectOversizedPageSizeWhenListingBooks() throws Exception {
        mockMvc.perform(get("/api/v1/books").param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void shouldRejectNegativePageWhenListingBooks() throws Exception {
        mockMvc.perform(get("/api/v1/books").param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void shouldRejectNonNumericPageWhenListingBooks() throws Exception {
        mockMvc.perform(get("/api/v1/books").param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("page"));
    }

    @Test
    void shouldOmitDescriptionAndCopiesWhenListingBooks() throws Exception {
        mockMvc.perform(get("/api/v1/books"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].description").doesNotExist())
                .andExpect(jsonPath("$.content[0].copies").doesNotExist());
    }

    @Test
    void shouldReturnCopiesWithStatusWhenGettingDetail() throws Exception {
        cleanCode.lendCopy();
        repository.save(cleanCode);

        mockMvc.perform(get("/api/v1/books/{bookId}", cleanCode.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(cleanCode.id().toString()))
                .andExpect(jsonPath("$.description").value("A test book."))
                .andExpect(jsonPath("$.totalCopies").value(3))
                .andExpect(jsonPath("$.availableCopies").value(2))
                .andExpect(jsonPath("$.copies.length()").value(3))
                .andExpect(jsonPath("$.copies[0].copyNo").value(1))
                .andExpect(jsonPath("$.copies[0].status").value("ON_LOAN"))
                .andExpect(jsonPath("$.copies[1].status").value("AVAILABLE"));
    }

    @Test
    void shouldReturnBookNotFoundWhenBookIdIsUnknown() throws Exception {
        mockMvc.perform(get("/api/v1/books/{bookId}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BOOK_NOT_FOUND"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void shouldRejectMalformedBookIdWhenGettingDetail() throws Exception {
        mockMvc.perform(get("/api/v1/books/{bookId}", "not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private static Book book(String title, String author, int copyCount) {
        return new Book(UUID.randomUUID(), title, author, "9780000000000", "Software", 2020,
                "A test book.", copyCount);
    }

    private static LibraryProperties properties() {
        return new LibraryProperties(
                new LibraryProperties.Loan(5, Period.ofDays(14)),
                new LibraryProperties.Page(20, 100));
    }
}

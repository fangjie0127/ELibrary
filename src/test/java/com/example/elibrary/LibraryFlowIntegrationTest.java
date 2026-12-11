package com.example.elibrary;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.book.domain.BookRepository;
import com.jayway.jsonpath.JsonPath;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The five required features driven end to end over HTTP, in one continuous flow.
 *
 * <p>MockMvc is built from the real web application context rather than through
 * {@code @AutoConfigureMockMvc}: that annotation moved to a separate Boot artifact, and the setup
 * here needs nothing beyond {@code spring-test}. The filters and advice are the application's own.
 *
 * <p>The book is created through the repository inside the test, with a random title. Assertions
 * therefore depend only on data this test owns — not on the seed catalogue, which the {@code test}
 * profile does not even load.
 */
@SpringBootTest
@ActiveProfiles("test")
class LibraryFlowIntegrationTest {

    private static final String MEMBER_HEADER = "X-Member-Id";
    private static final String MEMBER = "flow-member";

    private final WebApplicationContext context;
    private final BookRepository books;
    private MockMvc mockMvc;

    @Autowired
    LibraryFlowIntegrationTest(WebApplicationContext context, BookRepository books) {
        this.context = context;
        this.books = books;
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void shouldCompleteBrowseBorrowReturnBorrowFlowWhenDrivingTheApi() throws Exception {
        String title = "Integration Flow " + UUID.randomUUID();
        Book book = new Book(UUID.randomUUID(), title, "Test Author", "9780000000001", "Software",
                2024, "Flow test book.", 1);
        books.save(book);

        // 1. Browsing finds the book and reports one available copy.
        mockMvc.perform(get("/api/v1/books").param("q", title))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].availableCopies").value(1));

        // 2. Borrowing succeeds and points at the new loan.
        MvcResult borrowResult = mockMvc.perform(post("/api/v1/books/{bookId}/loans", book.id())
                        .header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.copyNo").value(1))
                .andReturn();
        String loanId = JsonPath.read(borrowResult.getResponse().getContentAsString(), "$.loanId");

        // 3. The loan shows up in the member's active loans, enriched with the title.
        mockMvc.perform(get("/api/v1/loans").header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loans.length()").value(1))
                .andExpect(jsonPath("$.loans[0].loanId").value(loanId))
                .andExpect(jsonPath("$.loans[0].title").value(title))
                .andExpect(jsonPath("$.loans[0].dueAt").exists());

        // 4. Returning closes the loan.
        mockMvc.perform(post("/api/v1/loans/{loanId}/return", loanId).header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RETURNED"));

        // 5. The active list is empty again.
        mockMvc.perform(get("/api/v1/loans").header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loans.length()").value(0));

        // 6. The copy can be borrowed again, which is what "returned" has to mean.
        mockMvc.perform(post("/api/v1/books/{bookId}/loans", book.id())
                        .header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isCreated());

        // 7. Detail view agrees: the only copy is out again.
        mockMvc.perform(get("/api/v1/books/{bookId}", book.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableCopies").value(0))
                .andExpect(jsonPath("$.copies[0].status").value("ON_LOAN"));
    }
}

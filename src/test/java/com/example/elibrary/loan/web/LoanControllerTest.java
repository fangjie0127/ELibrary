package com.example.elibrary.loan.web;

import java.time.Clock;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jayway.jsonpath.JsonPath;

import com.example.elibrary.book.domain.Book;
import com.example.elibrary.book.infrastructure.InMemoryBookRepository;
import com.example.elibrary.common.LibraryProperties;
import com.example.elibrary.common.web.GlobalExceptionHandler;
import com.example.elibrary.loan.application.LoanService;
import com.example.elibrary.loan.infrastructure.InMemoryLoanRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP contract of the borrow endpoint, running the real service and real rules behind MockMvc so
 * the 201/400/404/409 paths are the ones the application actually produces.
 */
class LoanControllerTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T09:00:00Z"), ZoneOffset.UTC);
    private static final String MEMBER_HEADER = "X-Member-Id";
    private static final String MEMBER = "member-1";

    private final InMemoryBookRepository books = new InMemoryBookRepository();
    private final InMemoryLoanRepository loans = new InMemoryLoanRepository();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        LoanService service = new LoanService(books, loans,
                new LibraryProperties(new LibraryProperties.Loan(5, Period.ofDays(14)),
                        new LibraryProperties.Page(20, 100)), CLOCK);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new LoanController(service))
                .setControllerAdvice(new GlobalExceptionHandler(CLOCK))
                .build();
    }

    @Test
    void shouldReturnCreatedWithLocationWhenBorrowing() throws Exception {
        Book book = book("Clean Code", 3);

        MvcResult result = mockMvc.perform(post("/api/v1/books/{bookId}/loans", book.id())
                        .header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith("/api/v1/loans/")))
                .andExpect(jsonPath("$.bookId").value(book.id().toString()))
                .andExpect(jsonPath("$.copyNo").value(1))
                .andExpect(jsonPath("$.borrowedAt").value("2026-01-01T09:00:00Z"))
                .andExpect(jsonPath("$.dueAt").value("2026-01-15T09:00:00Z"))
                .andReturn();

        String location = result.getResponse().getHeader("Location");
        String loanId = location.substring(location.lastIndexOf('/') + 1);
        assertThat(location).endsWith(loanId);
        assertThat(loans.findById(UUID.fromString(loanId))).isPresent();
    }

    @Test
    void shouldRejectMissingMemberHeaderWhenBorrowing() throws Exception {
        mockMvc.perform(post("/api/v1/books/{bookId}/loans", book("Clean Code", 1).id()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_MEMBER_ID"));
    }

    @Test
    void shouldRejectBlankMemberHeaderWhenBorrowing() throws Exception {
        mockMvc.perform(post("/api/v1/books/{bookId}/loans", book("Clean Code", 1).id())
                        .header(MEMBER_HEADER, "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_MEMBER_ID"));
    }

    @Test
    void shouldReturnConflictWithCodeWhenAllCopiesAreOnLoan() throws Exception {
        Book book = book("Domain-Driven Design", 1);
        mockMvc.perform(post("/api/v1/books/{bookId}/loans", book.id()).header(MEMBER_HEADER, "someone-else"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/books/{bookId}/loans", book.id()).header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOK_NOT_AVAILABLE"));
    }

    @Test
    void shouldReturnBookNotFoundWhenBorrowingUnknownBook() throws Exception {
        mockMvc.perform(post("/api/v1/books/{bookId}/loans", UUID.randomUUID()).header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BOOK_NOT_FOUND"));
    }

    @Test
    void shouldRejectMalformedBookIdWhenBorrowing() throws Exception {
        mockMvc.perform(post("/api/v1/books/{bookId}/loans", "not-a-uuid").header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void shouldReturnOkWithReturnedStatusWhenReturningLoan() throws Exception {
        String loanId = borrow(book("Clean Code", 1), MEMBER);

        mockMvc.perform(post("/api/v1/loans/{loanId}/return", loanId).header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loanId").value(loanId))
                .andExpect(jsonPath("$.memberId").value(MEMBER))
                .andExpect(jsonPath("$.status").value("RETURNED"))
                .andExpect(jsonPath("$.returnedAt").value("2026-01-01T09:00:00Z"));
    }

    @Test
    void shouldReturnForbiddenWhenReturningAnotherMembersLoan() throws Exception {
        String loanId = borrow(book("Clean Code", 1), "someone-else");

        mockMvc.perform(post("/api/v1/loans/{loanId}/return", loanId).header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("LOAN_NOT_OWNED"));
    }

    @Test
    void shouldReturnConflictWhenReturningLoanTwice() throws Exception {
        String loanId = borrow(book("Clean Code", 1), MEMBER);
        mockMvc.perform(post("/api/v1/loans/{loanId}/return", loanId).header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/loans/{loanId}/return", loanId).header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOAN_ALREADY_RETURNED"));
    }

    @Test
    void shouldReturnLoanNotFoundWhenReturningUnknownLoan() throws Exception {
        mockMvc.perform(post("/api/v1/loans/{loanId}/return", UUID.randomUUID()).header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LOAN_NOT_FOUND"));
    }

    @Test
    void shouldListActiveLoansWithTitleAndAuthorWhenRequestingMyLoans() throws Exception {
        Book book = book("Clean Code", 2);
        borrow(book, MEMBER);

        mockMvc.perform(get("/api/v1/loans").header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loans.length()").value(1))
                .andExpect(jsonPath("$.loans[0].bookId").value(book.id().toString()))
                .andExpect(jsonPath("$.loans[0].title").value("Clean Code"))
                .andExpect(jsonPath("$.loans[0].author").value("Some Author"))
                .andExpect(jsonPath("$.loans[0].copyNo").value(1))
                .andExpect(jsonPath("$.loans[0].dueAt").exists());
    }

    @Test
    void shouldReturnEmptyListWhenMemberHasNoActiveLoans() throws Exception {
        mockMvc.perform(get("/api/v1/loans").header(MEMBER_HEADER, MEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loans.length()").value(0));
    }

    @Test
    void shouldRejectMissingMemberHeaderWhenListingLoans() throws Exception {
        mockMvc.perform(get("/api/v1/loans"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_MEMBER_ID"));
    }

    private String borrow(Book book, String memberId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/books/{bookId}/loans", book.id())
                        .header(MEMBER_HEADER, memberId))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.loanId");
    }

    private Book book(String title, int copies) {
        Book book = new Book(UUID.randomUUID(), title, "Some Author", "9780000000000", "Software",
                2020, "A test book.", copies);
        books.save(book);
        return book;
    }
}

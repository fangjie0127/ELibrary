package com.example.elibrary.loan.web;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.elibrary.loan.application.LoanService;
import com.example.elibrary.loan.domain.Loan;

/**
 * Lending over HTTP: borrowing is a sub-resource action on a book, returning one on a loan, and the
 * member's current loans are a plain collection.
 *
 * <p>Member identity is a request header rather than a login, because there is no authentication in
 * this service. The header is declared optional here and validated in {@link LoanService}, so a
 * missing id is a domain-level rejection with a stable code instead of a framework 400 with a
 * different shape.
 */
@RestController
@RequestMapping("/api/v1")
public final class LoanController {

    private final LoanService loanService;

    public LoanController(LoanService loanService) {
        this.loanService = loanService;
    }

    @PostMapping("/books/{bookId}/loans")
    public ResponseEntity<BorrowResponse> borrow(@PathVariable UUID bookId,
                                                 @RequestHeader(name = "X-Member-Id", required = false) String memberId) {
        Loan loan = loanService.borrow(bookId, memberId);
        return ResponseEntity.created(URI.create("/api/v1/loans/" + loan.id()))
                .body(BorrowResponse.from(loan));
    }

    @PostMapping("/loans/{loanId}/return")
    public ResponseEntity<LoanResponse> returnLoan(@PathVariable UUID loanId,
                                                   @RequestHeader(name = "X-Member-Id", required = false) String memberId) {
        return ResponseEntity.ok(LoanResponse.from(loanService.returnLoan(loanId, memberId)));
    }

    @GetMapping("/loans")
    public ActiveLoansResponse myLoans(@RequestHeader(name = "X-Member-Id", required = false) String memberId) {
        return ActiveLoansResponse.of(loanService.findActiveLoans(memberId));
    }
}

package com.example.elibrary.loan.application;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Each rule is exercised on its own: no Spring, no repository, no service. That is the point of
 * taking the facts in through {@link BorrowContext}.
 */
class BorrowRuleTest {

    private static final int MAX_ACTIVE = 5;
    private static final UUID BOOK_ID = UUID.randomUUID();

    @Test
    void shouldAllowWhenActiveLoanCountIsBelowLimit() {
        LoanLimitRule rule = new LoanLimitRule(MAX_ACTIVE);

        assertThatCode(() -> rule.check(context(MAX_ACTIVE - 1, false)))
                .doesNotThrowAnyException();
    }

    @Test
    void shouldRejectWhenActiveLoanCountReachesLimit() {
        LoanLimitRule rule = new LoanLimitRule(MAX_ACTIVE);

        assertThatThrownBy(() -> rule.check(context(MAX_ACTIVE, false)))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.LOAN_LIMIT_REACHED));
    }

    @Test
    void shouldAllowWhenMemberHasNoActiveLoanOfBook() {
        DuplicateBookRule rule = new DuplicateBookRule();

        assertThatCode(() -> rule.check(context(0, false)))
                .doesNotThrowAnyException();
    }

    @Test
    void shouldRejectWhenMemberAlreadyHasActiveLoanOfBook() {
        DuplicateBookRule rule = new DuplicateBookRule();

        assertThatThrownBy(() -> rule.check(context(1, true)))
                .isInstanceOfSatisfying(LibraryException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.DUPLICATE_ACTIVE_LOAN));
    }

    private static BorrowContext context(long activeLoanCount, boolean alreadyBorrowedThisBook) {
        return new BorrowContext(BOOK_ID, "member-1", activeLoanCount, alreadyBorrowedThisBook);
    }
}

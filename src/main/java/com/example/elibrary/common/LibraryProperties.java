package com.example.elibrary.common;

import java.time.Period;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Tunable library policy, bound from {@code library.*}.
 *
 * <p>The values live in {@code application.properties}; this type only gives them a shape, so
 * changing the policy never means touching code.
 *
 * @param loan borrowing policy
 * @param page page window used by the catalogue listing
 */
@ConfigurationProperties(prefix = "library")
public record LibraryProperties(Loan loan, Page page) {

    /**
     * @param maxActive how many loans a member may hold at once
     * @param period    how long a loan lasts, e.g. {@code P14D}
     */
    public record Loan(int maxActive, Period period) {
    }

    /**
     * @param defaultSize page size used when the caller does not ask for one
     * @param maxSize     hard cap; a larger size is rejected rather than clamped, because a silently
     *                    shortened page looks like a correct answer to a wrong question
     */
    public record Page(int defaultSize, int maxSize) {
    }
}

package com.example.elibrary.common;

import java.time.Period;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Tunable library policy, bound from {@code library.*}.
 *
 * <p>Defaults live here rather than in {@code application.properties} so the service works without
 * any configuration while still allowing every value to be overridden.
 *
 * @param loan borrowing policy
 */
@ConfigurationProperties(prefix = "library")
public record LibraryProperties(Loan loan) {

    /** Declared once and reused by both the binder annotations and the fallback in the constructor. */
    static final String DEFAULT_MAX_ACTIVE = "5";
    static final String DEFAULT_PERIOD = "P14D";

    /**
     * Constructor binding leaves a nested value object {@code null} when no {@code library.loan.*}
     * property is set at all, so the defaults are applied here for that case.
     */
    public LibraryProperties {
        loan = (loan != null)
                ? loan
                : new Loan(Integer.parseInt(DEFAULT_MAX_ACTIVE), Period.parse(DEFAULT_PERIOD));
    }

    /**
     * @param maxActive how many loans a member may hold at once
     * @param period    how long a loan lasts, e.g. {@code P14D}
     */
    public record Loan(@DefaultValue(DEFAULT_MAX_ACTIVE) int maxActive,
                       @DefaultValue(DEFAULT_PERIOD) Period period) {
    }
}

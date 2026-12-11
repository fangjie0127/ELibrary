package com.example.elibrary.book.web;

import java.util.UUID;

import com.example.elibrary.book.domain.BookCopy;

/**
 * One physical copy inside a book's detail response.
 *
 * <p>{@code status} is a string rather than the domain {@code CopyStatus} enum so the JSON contract
 * does not change shape if the enum is ever renamed or split.
 */
public record CopyResponse(UUID copyId, int copyNo, String status) {

    public static CopyResponse from(BookCopy copy) {
        return new CopyResponse(copy.id(), copy.copyNo(), copy.status().name());
    }
}

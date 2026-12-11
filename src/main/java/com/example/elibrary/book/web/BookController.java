package com.example.elibrary.book.web;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.elibrary.book.application.BookQueryService;
import com.example.elibrary.common.web.PageResponse;

/**
 * Read-only HTTP surface for the catalogue.
 *
 * <p>Every method is a single delegation: parameter defaults and bounds live in
 * {@link BookQueryService}, so the same rules hold for any other caller. Nothing here may touch a
 * repository directly.
 */
@RestController
@RequestMapping("/api/v1/books")
public final class BookController {

    private final BookQueryService bookQueryService;

    public BookController(BookQueryService bookQueryService) {
        this.bookQueryService = bookQueryService;
    }

    @GetMapping
    public PageResponse<BookSummaryResponse> list(@RequestParam(required = false) String q,
                                                  @RequestParam(required = false) Integer page,
                                                  @RequestParam(required = false) Integer size) {
        return bookQueryService.search(q, page, size);
    }

    @GetMapping("/{bookId}")
    public BookDetailResponse detail(@PathVariable UUID bookId) {
        return bookQueryService.findById(bookId);
    }
}

package com.example.elibrary.common.error;

/**
 * Base type for business failures. Carries only an {@link ErrorCode}; translating that into an HTTP
 * status is the web layer's job.
 */
public class LibraryException extends RuntimeException {

    private final ErrorCode code;

    public LibraryException(ErrorCode code) {
        super(code.defaultMessage());
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}

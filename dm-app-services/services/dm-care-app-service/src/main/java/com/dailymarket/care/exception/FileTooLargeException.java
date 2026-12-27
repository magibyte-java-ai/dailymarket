package com.dailymarket.care.exception;

/**
 * An upload over the size limit. Answered as 413 with code VALIDATION_FAILED, reason FILE_TOO_LARGE and fields.file
 * (the storefront contract); the platform's ErrorCode has no 413, so CareExceptionHandler renders it.
 */
public class FileTooLargeException extends RuntimeException {

    public static final String MESSAGE = "Photos can be up to 5 MB";

    public FileTooLargeException() {
        super(MESSAGE);
    }
}

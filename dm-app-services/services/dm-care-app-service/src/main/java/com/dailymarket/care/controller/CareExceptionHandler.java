package com.dailymarket.care.controller;

import com.dailymarket.care.exception.FileTooLargeException;
import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.error.ProblemDetails;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/** Photos over the limit (ours or the multipart limit): 413 problem+json, reason FILE_TOO_LARGE, fields.file. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CareExceptionHandler {

    @ExceptionHandler({FileTooLargeException.class, MaxUploadSizeExceededException.class})
    public ResponseEntity<ProblemDetail> tooLarge(Exception ex) {
        ProblemDetail pd = ProblemDetails.of(ErrorCode.VALIDATION_FAILED, "FILE_TOO_LARGE", FileTooLargeException.MESSAGE,
                Map.of("file", FileTooLargeException.MESSAGE));
        pd.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(pd);
    }
}

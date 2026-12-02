package com.studypal.application.validation;

import com.studypal.domain.error.DomainException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static com.studypal.domain.error.DomainErrorCode.INVALID_VALUE;

/** Boundary validation for the text sizes and timestamp precision supported by persistence. */
public final class StorageLimits {
    private StorageLimits() { }

    /** Checks required insert values before SQL constraints can mask validation errors. */
    public static String nonblank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new DomainException(INVALID_VALUE, field + " must not be blank.");
        }
        return value;
    }

    public static String varchar(String value, int max, String field) {
        if (value != null && (value.codePointCount(0, value.length()) > max
                || !StandardCharsets.UTF_8.newEncoder().canEncode(value))) {
            throw new DomainException(INVALID_VALUE, field + " must be valid Unicode and fit " + max + " characters.");
        }
        return value;
    }

    public static String text(String value, String field) {
        if (value != null && (value.length() > 65_535 || !StandardCharsets.UTF_8.newEncoder().canEncode(value)
                || value.getBytes(StandardCharsets.UTF_8).length > 65_535)) {
            throw new DomainException(INVALID_VALUE, field + " must be valid Unicode and fit 65535 UTF-8 bytes.");
        }
        return value;
    }

    public static Instant micros(Instant value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
    }
}

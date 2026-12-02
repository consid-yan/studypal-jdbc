package com.studypal.domain.model.course;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record CourseCode(String value) {
    private static final int MAX_LENGTH = 50;

    public CourseCode {
        if (value == null || value.isBlank()) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Course code must not be blank");
        }
        value = value.strip();
        if (value.codePointCount(0, value.length()) > MAX_LENGTH) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE,
                    "Course code must not exceed " + MAX_LENGTH + " characters");
        }
    }
}

package com.studypal.application.assignment.port;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

import java.nio.charset.StandardCharsets;

public record LearningStepSuggestion(String title, String description) {
    private static final int MAX_TITLE_CODE_POINTS = 200;
    private static final int MAX_DESCRIPTION_BYTES = 65_535;

    public LearningStepSuggestion {
        if (title == null || title.isBlank() || title.codePointCount(0, title.length()) > MAX_TITLE_CODE_POINTS
                || !StandardCharsets.UTF_8.newEncoder().canEncode(title)) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE,
                    "A learning step title must be nonblank, valid Unicode and at most 200 characters.");
        }
        if (description != null && (description.length() > MAX_DESCRIPTION_BYTES
                || !StandardCharsets.UTF_8.newEncoder().canEncode(description)
                || description.getBytes(StandardCharsets.UTF_8).length > MAX_DESCRIPTION_BYTES)) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE,
                    "A learning step description must be valid Unicode and at most 65535 UTF-8 bytes.");
        }
    }
}

package com.studypal.domain.id;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record CourseId(long value) {
    public CourseId {
        if (value <= 0) {
            throw new DomainException(
                    DomainErrorCode.INVALID_ID,
                    "Course ID must be positive"
            );
        }
    }
}
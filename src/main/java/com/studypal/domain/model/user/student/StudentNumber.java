package com.studypal.domain.model.user.student;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record StudentNumber(long value) {
    public StudentNumber {
        if (value <= 0) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Invalid student number");
        }
    }
}

package com.studypal.domain.model.user.lecturer;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record EmployeeNumber(long value) {
    public EmployeeNumber {
        if (value <= 0) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Invalid employee number");
        }
    }
}

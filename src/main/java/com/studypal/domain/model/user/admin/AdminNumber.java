package com.studypal.domain.model.user.admin;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record AdminNumber(long value) {
    public AdminNumber {
        if (value <= 0) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Invalid admin number");
        }
    }
}

package com.studypal.domain.model.user.account;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

public record Username(String value) {
    public Username {
        if (value == null || value.isBlank()) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Username must not be blank");
        }
    }
}

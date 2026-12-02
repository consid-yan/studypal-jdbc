package com.studypal.domain.model.user.account;

import com.studypal.domain.error.DomainErrorCode;
import com.studypal.domain.error.DomainException;

import java.nio.charset.StandardCharsets;

public record Username(String value) {
    public Username {
        if (value == null || value.isBlank()) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Username must not be blank");
        }
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
            throw new DomainException(DomainErrorCode.INVALID_VALUE, "Username must contain valid Unicode text");
        }
    }
}
